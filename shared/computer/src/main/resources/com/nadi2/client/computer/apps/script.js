// Runs in macOS's own `osascript -l JavaScript`, before notes.js or mail.js. The command is the argument, its
// input one JSON object on stdin, and one line of JSON the answer, as of the helper nadi2-mac-apps. So nothing
// a bot writes becomes part of the script, or shows in the list of what runs.
ObjC.import("Foundation");

function run(words) {
  const given = $.NSFileHandle.fileHandleWithStandardInput.readDataToEndOfFile;
  const input = JSON.parse($.NSString.alloc.initWithDataEncoding(given, $.NSUTF8StringEncoding).js || "{}");
  try {
    if (!Object.hasOwn(commands, words[0])) return JSON.stringify({ error: "unsupported" });
    return JSON.stringify({ ok: commands[words[0]](input) });
  } catch (problem) {
    // macOS's numbers: the person does not let the app use the other one, and a thing that is not there.
    const known = { [-1743]: "denied", [-1728]: "target" };
    return JSON.stringify({ error: problem.code || known[problem.errorNumber] || "failed" });
  }
}

const refuse = (code) => Object.assign(new Error(code), { code });

/** At most that many characters, without half of one at the end. */
const shorten = (text, most) => {
  const last = text.charCodeAt(most - 1);
  return text.slice(0, last >= 0xd800 && last <= 0xdbff ? most - 1 : most);
};

const label = (text) => shorten(String(text || ""), 512);
