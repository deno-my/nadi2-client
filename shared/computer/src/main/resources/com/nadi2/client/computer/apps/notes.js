// The Mac's Notes, which only a script reaches.
const Notes = () => Application("Notes");

const summary = (note) => ({
  id: note.id(),
  title: label(note.name()),
  folder: label(note.container().name()),
  modifiedAt: note.modificationDate().toISOString(),
});

/** With the account, which is the folder of the outermost folder. */
const placed = (note) => {
  if (note.passwordProtected() !== false) throw refuse("target");
  const accounts = Notes().accounts.id();
  let place = note.container();
  for (let depth = 0; depth < 50; depth++) {
    const id = place.id();
    if (accounts.includes(id)) return { ...summary(note), accountId: id, accountName: place.name() };
    place = place.container();
  }
  throw refuse("target");
};

const same = (one, other, keys) => keys.every((key) => one[key] === other[key]);

const commands = {
  access() {
    Notes().defaultAccount.name();
    return true;
  },

  /** Where a new note goes. */
  destination() {
    const account = Notes().defaultAccount;
    const folder = account.defaultFolder;
    return { accountId: account.id(), accountName: account.name(), folderId: folder.id(), name: folder.name() };
  },

  summary: ({ noteId }) => placed(Notes().notes.byId(noteId)),

  search({ query, limit }) {
    const has = { _contains: query };
    const found = Notes().notes.whose({ _or: [{ name: has }, { plaintext: has }] }).id();
    const notes = [];
    // By its id: a sync can change which note is the first or the second one meanwhile.
    for (const id of found) {
      try {
        const note = Notes().notes.byId(id);
        if (note.passwordProtected() !== false) continue;
        if (notes.length === limit) return { notes, truncated: true };
        notes.push(summary(note));
      } catch (problem) {
        if (problem.errorNumber !== -1728) throw problem;
      }
    }
    return { notes, truncated: false };
  },

  /** Only the note the person allowed: as it was then, before and after it is read. */
  read({ approved, most }) {
    const note = Notes().notes.byId(approved.id);
    const check = () => {
      const now = placed(note);
      if (!same(now, approved, ["id", "title", "folder", "modifiedAt", "accountId", "accountName"])) throw refuse("target");
    };
    check();
    const text = note.plaintext();
    check();
    return { text: shorten(text, most), truncated: text.length > most };
  },

  create({ place, title, text }) {
    const account = Notes().accounts.byId(place.accountId);
    const folder = account.folders.byId(place.folderId);
    if (account.name() !== place.accountName || folder.name() !== place.name) throw refuse("target");
    const plain = (words) => words.replace(/[&<>"]/g, (sign) => `&#${sign.charCodeAt(0)};`);
    const body = `<div><h1>${plain(title)}</h1></div><pre><span>${plain(text)}</span></pre>`;
    return summary(Notes().make({ new: "note", at: folder, withProperties: { body } }));
  },
};
