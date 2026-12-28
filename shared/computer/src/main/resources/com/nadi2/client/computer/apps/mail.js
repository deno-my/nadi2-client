// The Mac's Mail, which only a script reaches. It reads, and opens a draft for the person. Nothing here sends.
const Mail = () => Application("Mail");
const mailbox = (sent) => (sent ? Mail().sentMailbox : Mail().inbox);
const accountOf = (message) => message.mailbox().account();
const copyId = (message) => `${message.id()}:${accountOf(message).id()}`;

/** Null for one the server could not take: without an id, or a date. */
const summary = (message, sent) => {
  const messageId = message.messageId();
  const date = message.dateReceived();
  if (typeof messageId !== "string" || !messageId.trim() || messageId.length > 998 || !date) return null;
  return {
    messageId,
    mailbox: sent ? "sent" : "inbox",
    account: label(accountOf(message).name()),
    from: label(message.sender()),
    subject: label(message.subject()),
    receivedAt: date.toISOString(),
  };
};

/** The one message with that id that also fits. Copies of one message have the same id. */
const only = ({ messageId, sent }, fits) => {
  const found = mailbox(sent).messages.whose({ messageId })().filter(fits);
  if (found.length !== 1) throw refuse("target");
  return found[0];
};

const commands = {
  access() {
    Mail().accounts.name();
    return true;
  },

  summary(input) {
    const { account, copy, sent } = input;
    const message = only(input, (one) => (!account || label(accountOf(one).name()) === account) && (!copy || copyId(one) === copy));
    const found = summary(message, sent);
    if (!found) throw refuse("target");
    return { ...found, copyId: copyId(message) };
  },

  search({ query, sent, limit }) {
    const has = { _contains: query };
    const found = mailbox(sent).messages.whose({ _or: [{ subject: has }, { sender: has }] });
    // All dates at once, and then only the newest messages, as each question to Mail takes a while.
    const dates = found.dateReceived();
    const all = found();
    if (dates.length !== all.length) throw refuse("target");
    const newest = all
      .map((message, index) => ({ message, date: dates[index] }))
      .filter(({ date }) => date)
      .sort((one, other) => other.date - one.date);
    const messages = [];
    for (const { message, date } of newest) {
      if (messages.length === limit) break;
      const item = summary(message, sent);
      if (!item) continue;
      // Mail got new messages in between, and these are not the ones the dates were of.
      if (item.receivedAt !== date.toISOString()) throw refuse("target");
      messages.push({ ...item, copyId: copyId(message) });
    }
    return { messages, truncated: newest.length > messages.length };
  },

  /** Only the copy the person allowed. */
  read(input) {
    const { copy, sent, most } = input;
    const message = only(input, (one) => copyId(one) === copy);
    const found = summary(message, sent);
    if (!found) throw refuse("target");
    const text = String(message.content() || "");
    const [to, cc] = [message.toRecipients, message.ccRecipients].map((people) => people.address().map(label));
    return {
      ...found,
      copyId: copy,
      to: to.slice(0, 100),
      cc: cc.slice(0, 100),
      text: shorten(text, most),
      truncated: text.length > most || to.length > 100 || cc.length > 100,
    };
  },

  draft({ to, cc, subject, text }) {
    const mail = Mail();
    const draft = mail.OutgoingMessage({ subject, content: text, visible: false });
    mail.outgoingMessages.push(draft);
    for (const address of to) draft.toRecipients.push(mail.ToRecipient({ address }));
    for (const address of cc) draft.ccRecipients.push(mail.CcRecipient({ address }));
    draft.save();
    draft.visible = true;
    return { subject: label(draft.subject()) };
  },
};
