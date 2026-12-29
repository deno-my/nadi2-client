//! Reads requests, runs them one after another and answers each. `cancel`, `open` and `close` do not wait
//! for their turn: they first stop what is running and drop what is waiting.

use std::collections::VecDeque;
use std::io::{BufRead, Read, Write};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Condvar, Mutex, MutexGuard};
use std::thread;
use std::time::{Duration, Instant};

use serde_json::Value;

use crate::desktop::Desktop;
use crate::protocol::{Call, Code, MAX_LINE, Refusal, Request, answer, noticed, parse};
use crate::session::{Session, Stop};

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

struct Shared<W> {
    queue: Mutex<Queue>,
    changed: Condvar,
    /// Moves on each time everything asked for so far is to stop.
    generation: Arc<AtomicU64>,
    out: Mutex<W>,
}

impl<W: Write> Shared<W> {
    fn queue(&self) -> MutexGuard<'_, Queue> {
        self.queue.lock().unwrap_or_else(|e| e.into_inner())
    }

    fn send(&self, id: Option<u64>, result: &Result<Value, Refusal>) {
        self.write(answer(id, result));
    }

    fn write(&self, mut line: String) {
        line.push('\n');
        let mut out = self.out.lock().unwrap_or_else(|e| e.into_inner());
        // When the app is gone stdin closes as well, and that is what ends the helper.
        let _ = out.write_all(line.as_bytes()).and_then(|()| out.flush());
    }

    /// Answers the requests that will not be run.
    fn refuse(&self, jobs: impl IntoIterator<Item = Job>, code: Code, message: &str) {
        for job in jobs {
            self.send(Some(job.request.id), &Err(Refusal::new(code, message)));
        }
    }

    fn add(&self, request: Request) {
        let ends_all = matches!(request.call, Call::Cancel | Call::Open(_) | Call::Close);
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
            self.send(Some(job.request.id), &result);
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

/// Returns once `input` has closed and nothing is held any more. False when the last call would not end.
pub fn serve<D, R, W>(session: Session<D>, mut input: R, output: W) -> bool
where
    D: Desktop + 'static,
    R: BufRead,
    W: Write + Send + 'static,
{
    let shared = Arc::new(Shared {
        queue: Mutex::new(Queue::default()),
        changed: Condvar::new(),
        generation: Arc::new(AtomicU64::new(0)),
        out: Mutex::new(output),
    });
    let worker = Arc::clone(&shared);
    let teller = Arc::clone(&shared);
    let session = session.telling(Arc::new(move |person| teller.write(noticed(person))));
    let thread = thread::spawn(move || worker.work(session));

    while !thread.is_finished() {
        let mut line = Vec::new();
        let limit = MAX_LINE as u64 + 1;
        match input.by_ref().take(limit).read_until(b'\n', &mut line) {
            Ok(0) | Err(_) => break,
            Ok(_) => {}
        }
        if line.len() > MAX_LINE {
            // The rest of the line would be read as more requests.
            let refusal = Refusal::new(Code::BadRequest, "The line is too long");
            shared.send(None, &Err(refusal));
            break;
        }
        if line.iter().all(u8::is_ascii_whitespace) {
            continue;
        }
        match parse(&line) {
            Ok(request) => shared.add(request),
            Err((id, refusal)) => shared.send(id, &Err(refusal)),
        }
    }

    shared.generation.fetch_add(1, Ordering::SeqCst);
    let mut queue = shared.queue();
    queue.closed = true;
    queue.jobs.clear();
    shared.changed.notify_all();
    let deadline = Instant::now() + LAST_WAIT;
    while !queue.ended && !thread.is_finished() {
        let left = deadline.saturating_duration_since(Instant::now());
        if left.is_zero() {
            return false;
        }
        let wait = left.min(Duration::from_millis(100));
        queue = shared
            .changed
            .wait_timeout(queue, wait)
            .unwrap_or_else(|e| e.into_inner())
            .0;
    }
    queue.ended
}

#[cfg(test)]
#[path = "server_tests.rs"]
mod tests;
