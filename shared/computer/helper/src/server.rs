//! Reads requests and answers each. Those of one session run one after another, and beside those of the others.
//! `cancel`, `open`, `close` and `end` do not wait for their turn: they first stop what is running in their own
//! session and drop what is waiting there.

use std::collections::{BTreeMap, HashSet, VecDeque};
use std::io::{BufRead, Read, Write};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Condvar, Mutex, MutexGuard};
use std::thread::{self, JoinHandle};
use std::time::{Duration, Instant};

use serde_json::{Value, json};

use crate::desktop::{Answer, Desktop};
use crate::protocol::{Call, Code, MAX_LINE, Refusal, Request, answer, noticed, parse};
use crate::session::{Session, Stop};
use crate::together::Together;

/// How long a running call may take to stop once stdin has closed. The system waits for no app forever.
const LAST_WAIT: Duration = Duration::from_secs(3);

struct Job {
    request: Request,
    stop: Stop,
    first: bool,
}

#[derive(Default)]
struct Queue {
    jobs: VecDeque<Job>,
    running: bool,
    closed: bool,
    ended: bool,
}

/// Where the answers go, a whole line at a time.
struct Out<W>(Mutex<W>);

impl<W: Write> Out<W> {
    fn write(&self, mut line: String) {
        line.push('\n');
        let mut out = self.0.lock().unwrap_or_else(|e| e.into_inner());
        // When the app is gone stdin closes as well, and that is what ends the helper.
        let _ = out.write_all(line.as_bytes()).and_then(|()| out.flush());
    }
}

/// What one session was asked for.
struct Lane<W> {
    session: u64,
    queue: Mutex<Queue>,
    changed: Condvar,
    /// Moves on each time everything asked for so far is to stop.
    generation: Arc<AtomicU64>,
    out: Arc<Out<W>>,
}

impl<W> Lane<W> {
    fn queue(&self) -> MutexGuard<'_, Queue> {
        self.queue.lock().unwrap_or_else(|e| e.into_inner())
    }

    /// Stops what runs, and lets nothing that waits begin.
    fn close(&self) {
        self.generation.fetch_add(1, Ordering::SeqCst);
        let mut queue = self.queue();
        queue.closed = true;
        queue.jobs.clear();
        self.changed.notify_all();
    }

    /// Whether it let go of everything by then.
    fn ended_by(&self, deadline: Instant, thread: &JoinHandle<()>) -> bool {
        let mut queue = self.queue();
        while !queue.ended && !thread.is_finished() {
            let left = deadline.saturating_duration_since(Instant::now());
            if left.is_zero() {
                return false;
            }
            let wait = left.min(Duration::from_millis(100));
            queue = self
                .changed
                .wait_timeout(queue, wait)
                .unwrap_or_else(|e| e.into_inner())
                .0;
        }
        queue.ended
    }
}

impl<W: Write> Lane<W> {
    fn send(&self, id: u64, result: &Result<Value, Refusal>) {
        self.out.write(answer(Some(self.session), Some(id), result));
    }

    /// Answers the requests that will not be run.
    fn refuse(&self, jobs: impl IntoIterator<Item = Job>, code: Code, message: &str) {
        for job in jobs {
            self.send(job.request.id, &Err(Refusal::new(code, message)));
        }
    }

    fn add(&self, request: Request) {
        let ends_all = matches!(
            request.call,
            Call::Cancel | Call::Open(_) | Call::Close | Call::End
        );
        let mut queue = self.queue();
        let mut dropped = VecDeque::new();
        if ends_all {
            self.generation.fetch_add(1, Ordering::SeqCst);
            // Another cancel that waits still has to let go of the keys and say so.
            let (stays, goes) = std::mem::take(&mut queue.jobs)
                .into_iter()
                .partition(|job| matches!(job.request.call, Call::Cancel | Call::Close));
            (queue.jobs, dropped) = (stays, goes);
        }
        let stop = |generation: &Arc<AtomicU64>| {
            Stop::new(Arc::clone(generation), generation.load(Ordering::SeqCst))
        };
        for job in &mut queue.jobs {
            if ends_all {
                job.stop = stop(&self.generation);
            }
        }
        let first = !queue.running && queue.jobs.is_empty();
        queue.jobs.push_back(Job {
            request,
            stop: stop(&self.generation),
            first,
        });
        drop(queue);
        self.changed.notify_all();
        self.refuse(dropped, Code::Cancelled, "It was cancelled before it began");
    }

    fn work<D: Desktop>(&self, mut session: Session<D>) {
        loop {
            let mut queue = self.queue();
            queue.running = false;
            while queue.jobs.is_empty() && !queue.closed {
                queue = self.changed.wait(queue).unwrap_or_else(|e| e.into_inner());
            }
            if queue.closed {
                break;
            }
            let Some(job) = queue.jobs.pop_front() else {
                continue;
            };
            queue.running = true;
            drop(queue);

            let call = &job.request.call;
            let start = Instant::now();
            let result = session.run(call, &job.stop, job.first);
            if let Err(refusal) = &result {
                if call.acts() {
                    session.release();
                }
                // Never the message: only the method, the kind of refusal and the time.
                let time = start.elapsed().as_millis();
                eprintln!("{}: {:?} after {time} ms", call.name(), refusal.code);
                if refusal.code.ends_queue() {
                    self.drop_actions();
                }
            }
            if matches!(call, Call::End) {
                // Said once there is nothing left of it.
                drop(session);
                self.send(job.request.id, &result);
                self.queue().ended = true;
                self.changed.notify_all();
                return;
            }
            self.send(job.request.id, &result);
        }
        session.release();
        self.queue().ended = true;
        self.changed.notify_all();
    }

    fn drop_actions(&self) {
        let mut queue = self.queue();
        let (goes, stays): (VecDeque<Job>, VecDeque<Job>) = std::mem::take(&mut queue.jobs)
            .into_iter()
            .partition(|job| job.request.call.acts());
        queue.jobs = stays;
        drop(queue);
        let message = "An action before it found the window changed or the user in control";
        self.refuse(goes, Code::Dropped, message);
    }
}

/// The sessions that run, and the numbers of those that ended.
struct Sessions<W> {
    running: BTreeMap<u64, (Arc<Lane<W>>, JoinHandle<()>)>,
    ended: HashSet<u64>,
}

impl<W> Sessions<W> {
    /// Forgets those that are done. False when one stopped by a fault: nothing it held was let go of.
    fn are_well(&mut self) -> bool {
        self.running
            .retain(|_, (lane, thread)| !(lane.queue().ended && thread.is_finished()));
        self.running
            .values()
            .all(|(_, thread)| !thread.is_finished())
    }
}

/// Runs the requests of each session on a thread of its own, with what `make` gives. Returns once `input` has
/// closed and nothing is held any more. False when a last call would not end.
pub fn serve<D, R, W, F>(together: Together, make: F, mut input: R, output: W) -> bool
where
    D: Desktop + 'static,
    R: BufRead,
    W: Write + Send + 'static,
    F: Fn() -> Answer<Session<D>>,
{
    let together = Arc::new(together);
    let out = Arc::new(Out(Mutex::new(output)));
    let mut sessions = Sessions {
        running: BTreeMap::new(),
        ended: HashSet::new(),
    };

    while sessions.are_well() {
        let mut line = Vec::new();
        let limit = MAX_LINE as u64 + 1;
        match input.by_ref().take(limit).read_until(b'\n', &mut line) {
            Ok(0) | Err(_) => break,
            Ok(_) => {}
        }
        if line.len() > MAX_LINE {
            // The rest of the line would be read as more requests.
            let refusal = Refusal::new(Code::BadRequest, "The line is too long");
            out.write(answer(None, None, &Err(refusal)));
            break;
        }
        if line.iter().all(u8::is_ascii_whitespace) {
            continue;
        }
        let request = match parse(&line) {
            Ok(request) => request,
            Err(unread) => {
                out.write(answer(unread.session, unread.id, &Err(unread.refusal)));
                continue;
            }
        };
        let (number, id) = (request.session, request.id);
        if sessions.ended.contains(&number) {
            let refusal = Refusal::new(Code::NotAllowed, "That session has ended");
            out.write(answer(Some(number), Some(id), &Err(refusal)));
            continue;
        }
        let ends = matches!(request.call, Call::End);
        if let Some((lane, _)) = sessions.running.get(&number) {
            lane.add(request);
        } else if ends {
            out.write(answer(Some(number), Some(id), &Ok(json!({}))));
        } else {
            let session = match make() {
                Ok(session) => session.joining(Arc::clone(&together), number),
                Err(refusal) => {
                    out.write(answer(Some(number), Some(id), &Err(refusal)));
                    continue;
                }
            };
            let lane = Arc::new(Lane {
                session: number,
                queue: Mutex::new(Queue::default()),
                changed: Condvar::new(),
                generation: Arc::new(AtomicU64::new(0)),
                out: Arc::clone(&out),
            });
            let teller = Arc::clone(&out);
            let tell = move |person| teller.write(noticed(number, person));
            let session = session.telling(Arc::new(tell));
            lane.add(request);
            let worker = Arc::clone(&lane);
            let thread = thread::spawn(move || worker.work(session));
            sessions.running.insert(number, (lane, thread));
        }
        if ends {
            sessions.ended.insert(number);
        }
    }

    for (lane, _) in sessions.running.values() {
        lane.close();
    }
    let deadline = Instant::now() + LAST_WAIT;
    // Each gets the same deadline, so none is passed over for another that hangs.
    let mut well = true;
    for (lane, thread) in sessions.running.values() {
        well &= lane.ended_by(deadline, thread);
    }
    well
}

#[cfg(test)]
#[path = "server_tests.rs"]
mod tests;
