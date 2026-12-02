# Changelog

What changed in each release of LLeMbas for Android. Versions follow SemVer: the `1.0.0-beta.N`
releases are the betas of 1.0.0 and come off `dev`; a release without a suffix comes off `main`.

## Unreleased

## [1.0.0-beta.18] — 2026-12-03

A round of checking: the code, the words, what an outside app can make the app do. Fixes only.

### Fixed

- **A beta is offered the release.** The app's own installer compared versions by a rule of its
  own, by which 1.0.0 was not newer than 1.0.0-beta.N: *Install* would have answered "This is the
  newest version". It now compares as the rest of the app does.
- **A list read a page at a time no longer ends the app.** The chats in the drawer, the archived
  chats and a schedule's runs ask for their next page when the list's end comes into view; while
  that page was on its way a second request for it could start, and the same rows arriving twice
  closed the app. One page is read at a time, and no row is added twice.
- **After a switch of instance the drawer is the new instance's.** It showed the other
  instance's chats and its Reports badge until its own list had been read -- for good, if that
  read failed -- and an instance refused as too old left the next one refused as well.
- **A photo taken with the phone turned is attached.** When the screen was made again on the way
  back from the camera, the photo was dropped without a word.
- **Pause in a scheduled task's notification asks for the unlock**, as Allow once, Deny, Run
  again and Mark read do: it acts on the account, and a lock screen that shows notifications in
  full offered it to whoever held the phone.
- **A file picked for a message is opened as a shared one is.** What a picker answers is another
  app's word; one that named a file of this app's own (a copy it holds for another app, a path
  into its data) was read with the app's own rights and would have been attached. Only the photo
  the camera took for the message is the app's own.
- **A photo whose upload failed does not stay on the phone.** It goes with the other copies at
  sign-out and on a switch of instance, and by its age when the app starts.
- **The sign-in page scrolls**: a long sentence about a certificate, large type and the keyboard
  could push *Continue* out of reach.
- A failure of the app's own installer is said in the app's words, not a library's.

### Changed

- **Words.** The wake word is under *Settings › Wake word*, and the assistant's hint now says so
  (it named a place under *Assistant*). *Voice input › LLeMbas* no longer says the recording goes
  "nowhere else": the phone sends it to your instance only, and the instance writes it down with
  the speech model set up there. *Look for new versions* says when GitHub's list is read:
  whenever the instance cannot say which release goes with it. Signing in no longer compares
  itself to the CLI, and "speaks a newer app API" is "is newer than this app can work with". A
  linked machine is a "computer" in a new agent chat as it is everywhere else.
- **Translations.** *Set as default* and *Switch instance* were English in every language.
  Slovak, Czech and French used two or three words for a chat, and Slovak and Czech two for a
  notification: one each now, the instance's own. German, Spanish and Hungarian addressed you
  formally in some sentences and informally in others, Italian likewise; each now keeps to the
  form the instance's own sentences use. Translations are the engineers' own and not proofread.

## [1.0.0-beta.17] — 2026-12-01

How the app connects to an instance, brought in line with the other LLeMbas clients. Fixes only.

### Fixed

- **An instance that signed the phone out is noticed.** When an instance refuses the app's token
  (it was revoked there, or it expired), that instance -- not whichever happens to be in use --
  is marked signed out, nothing more is asked with the dead token, and a page offers *Sign in
  again* in one step. Chats being written, the settings kept for the instance and every other
  instance stay as they were. Before, each screen showed the server's refusal and the app went on
  as if signed in. A "not allowed" (403) is still just the server's sentence, and a refusal
  passed on from a provider behind the instance signs nobody out.
- **One rule for the address.** `HTTPS://Example.org/`, `example.org/chat?x=1` and
  `example.org:8443/` are read as the other LLeMbas clients read them: the scheme in any case,
  the host in lower case, the path dropped. An `http://` address is answered where it is typed
  -- this app needs https -- instead of failing later with a library's error.
- **The address you typed is the one kept.** A new sign-in stores the address as it was typed
  (read by the rule above), not the one the instance says of itself, and the sign-in itself goes
  only to that address: an instance whose proxy makes it name another host says so in words.
  Instances already on the phone are untouched -- same entry, same token, same settings, same
  notifications -- and signing in again to one of them, by either address, refreshes that entry
  rather than adding a second one.
- **An instance can say the app is too old.** Where an instance names the oldest version of
  the app it works with (`min_clients` in its discovery document) and this one is older, the app
  says so with both versions and does not go on.
- **Each failure says what it is.** Cannot be reached, did not answer in time, a certificate the
  phone does not trust (with where to install the CA), no LLeMbas instance at the address, "the
  server answered 502", an instance too old, an app too old: one sentence each. A server in
  trouble is no longer "not a LLeMbas instance", and another service is no longer "an older
  LLeMbas".
- **A sign-in ends by its real reason.** Only an expired code is "the code expired"; a server
  that restarts or a network that drops while you approve in the browser no longer ends the
  sign-in; too many sign-ins is said in the server's words. Cancelling a sign-in no longer
  leaves an error line under the address.
- **A dead connection is noticed.** A stream that says nothing for 45 seconds (the instance
  sends a keepalive every 15) is opened again, instead of being followed for ever after the
  phone changed network.
- **One reconnect schedule.** Streams are opened again after 1 second doubling to 60, each
  jittered by a fifth, and quickly again only after a connection held for half a minute. "Too
  many requests" (429) waits as long as the instance asks.

### Changed

- **The app names itself.** Every request carries `User-Agent: llembas-android/<version>`, and
  the sign-in sends the same string, so an instance's list of devices shows which app and
  version signed in.

## [1.0.0-beta.16] — 2026-11-26

### Added

- **Default instance and quick drawer switcher.** Choose a **Default** account
  or instance in Settings → Instances (marked with a badge and opened on cold
  starts, as well as used by Assistant, Widget, and Share actions). Switch
  between saved accounts and instances directly from the navigation drawer or
  add another account with quick-pick chips for existing servers.
- **Per-account actions in Settings.** Every saved account row now offers
  *Set as default* and *Sign out* from its overflow menu (not only the active
  account).

### Changed

- **Per-instance preferences isolation.** Assistant model, last assistant chat,
  and account language are now stored per instance rather than leaking across
  accounts when switching.

## [1.0.0-beta.15] — 2026-11-24

What is said here of shown files and of an edit's diff needs an instance newer than LLeMbas
2.0.0-beta.18. On an older one the app behaves as before.

### Added

- **A file an agent shows is in the chat, whatever it is.** When an agent puts a file in front
  of you that is not text -- a screenshot it took, a recording, a report -- the reply holds it
  where generated media is: a picture is drawn, with its name under it; sound and video have
  Play and the app's own player; a PDF has Open, which lays its pages out over the chat. A 3D
  model, an archive, a text file that came this way and any other file are a row with the
  file's name, what it is in words and its size. A kind the app has not heard of is a "File",
  never an empty place. Every one of them has Open in Files, Download, Share and Open with.
  Whether a file is shown does not depend on what the model itself can read.
- **An edit's approval card shows what would change.** Where a linked computer asks before an
  edit, the card lists each file with the lines that go and the lines that come, marked by a
  sign and by colour, with a little unchanged text around them; a new file and a deleted one
  say so. Long lines scroll sideways inside their own box; a long change is folded to its first
  lines with "Show all". Both texts are drawn as plain text. Allow and Deny are as they were.
  A character that cannot be seen or that changes the direction of a line, in a line or in a
  path, is written as its code point (`<U+202E>`), so what the card shows is what is written. A
  file whose line endings change says so once instead of showing every line twice. A very long
  change is compared only at its beginning and says so, and is worked out beside the screen,
  not in it. The call's arguments stay in view when there is no change to show.

### Changed

- **A picture in a chat is fetched only while the app is in front of an unlocked phone**, like
  every other file of the account; one that comes into view behind the lock waits. The
  assistant's sheet counts as the app in front, so a picture in it is fetched as before.
- **"Open with" offers a file as what it is.** The type handed to the other app is read from the
  file's own first bytes, or from its name's extension where the bytes carry no mark, and no
  longer taken from what the instance said of it.
- Pinned to the server's `dev` at `809b87b`. A linked computer's files and the editor's two
  models are read from the instance and not shown anywhere yet: this app has no browser for a
  computer's files and no screen for the editor's settings.

- **The launcher icon is the app's own**: the LLeMbas leaf with a small phone beside it, so the app
  is told apart from the other LLeMbas products. The notification icon stays the leaf.

## [1.0.0-beta.14] — 2026-11-24

What is said here of replies that start by themselves needs an instance newer than LLeMbas
2.0.0-beta.17. On an older one the app behaves as before.

### Added

- **An open chat shows a reply it did not ask for, as it is written.** When a subagent finishes
  and the main agent answers, when a scheduled task's result or a finished generation wakes the
  chat, or when the linked computer starts a turn itself, the reply appears and is written in
  front of you, with its tools and cards, instead of only after the chat was opened again.
  Coming back to the app reads the chat once, for what happened meanwhile. Such a reply is
  followed only while the app is in front of an unlocked phone: locked or in the background the
  app lets it go and asks the instance nothing, and on your return it picks up where the chat
  is then. A reply you asked for yourself goes on being received, as before.
- **The list of chats moves by itself.** While the drawer is open, a chat a reply starts in
  goes to the top and shows its dot, and the dot of a reply being written goes when the reply
  ends, without the drawer being closed and opened.

- **A message that waits can be sent now or discarded.** Under a message that has not been
  given to a model yet -- queued behind a reply, or waiting on a linked computer -- there are
  "Send now" and "Discard", as on the web page. Send now starts its reply, which is written in
  front of you like any you asked for; Discard asks once and takes the message away. Where the
  instance refuses (a reply is still being written; the message is no longer waiting), it says
  so in its own words and the chat is read again. A waiting message is not offered Edit: the
  instance refuses that. Needs an instance that has these two actions.

### Changed

- **A waiting message says how it waits**, in the instance's words. One of which it is not
  known whether it reached the linked computer says so, instead of looking queued: the
  instance does not send it by itself. One the computer holds says that the computer has it
  and takes it in with its next turn.
- **A turn the linked computer started is a quiet note**, as a schedule's line is: it never
  looks like something you typed.
- In an agent chat, a finished reply that holds nothing, after such a turn, says "The reply to
  this was not recorded." in one line. Older instances left a few of these as blank rows.

### Fixed

- **The chat keeps its place.** At the end of the chat you stay at the end; anywhere else, what
  you are reading does not move.
  - Reading the chat again (after an edit, a queued message, a reply that woke the chat) no
    longer takes away the earlier messages you had loaded, and with them the row you were
    reading.
  - The app's own scroll to the end can no longer be taken for you scrolling away, which
    stopped the chat from following a reply although you had not touched it. The assistant's
    sheet has the same fix.
  - Scrolling up with a mouse wheel, a keyboard or a screen reader while a reply arrives no
    longer throws you back to the end: only a finger used to count as you scrolling.
  - A reply's foot is as tall while it is written as when it has finished, so the end of a
    reply no longer changes the height of the page.

## [1.0.0-beta.13] — 2026-11-19

For Files, generated media and MCP servers as described here the instance must be newer than
LLeMbas 2.0.0-beta.16. On an older one Files lists and shows text as before, and says so where
it cannot do more.

### Added

- **Files is a file manager.** Upload from the phone (several at once, with progress; a file
  over the instance's limit is refused in the instance's own words and the others still go),
  make a folder or a text file, rename, move and copy by walking to the folder rather than
  typing a path, and delete to the trash. A long press chooses; with several chosen, a bar moves,
  copies, downloads, shares or deletes them all, and says which the instance refused.
- **The trash and a file's versions.** What was deleted can be restored or removed for good,
  one thing or everything. A file's earlier versions are listed, and any of them can be made
  the file again without losing the others, or saved to the phone as it was.
- **Download, Open with and Share.** A file is saved where you choose in the phone's own
  "Save to" page; several files or a folder come as one zip. Open with and Share hand another
  app a copy from the app's private storage, which is deleted an hour later, and at once when
  you sign out or switch instance. The app asks for no storage permission.
- **Text files can be edited.** Markdown, code, plain text, a page's source and a table's text,
  up to the instance's 1 MB. If the file changed on the instance while you were writing, nothing
  is written over: you choose Reload or Save anyway. Leaving with unsaved text asks first.
- **A viewer for each kind of file.** Pictures, with zoom and pan; PDFs, page by page; sound and
  video, streamed, with seeking; CSV and TSV as a grid; notebooks as their cells' text; an
  archive as the list of what is inside it, with nothing unpacked. For 3D models and anything
  else: what it is, with Download, Open with and Share. A PDF is shown up to 100 MB and 2000
  pages. An HTML page and an SVG are shown as their source -- the app draws nothing a file
  could script.
- **"Save to Files" in the share sheet.** Something shared from another app can be kept in a
  folder of your files instead of being sent into a chat; shared text is kept as a note. If a
  file is refused, Save again goes on from that file and does not send the earlier ones twice.
- **The share sheet says what came in.** Each shared file is listed with its name and size
  before anything is sent, and the instance is asked nothing until you choose what to do.
- **What a model makes is shown in the chat.** A picture, a video, a piece of music or a 3D
  model the instance made has a card in the reply: the picture drawn, video and music with
  Play, a 3D model as what it is. Each card leads to the file in Files -- where it is now, also
  after it was renamed or moved -- saves it where you choose, shares it, or opens it with
  another app.
- **A long generation shows how it stands.** A video or a track takes minutes. Its card says
  what is being made, whether it is waiting or running and for how long, and has Cancel. When
  it is ready the card becomes the player and the chat says so; when it was not made, the card
  says why in the instance's own words. Nothing of this is shown over the lock screen, and the
  app posts no notification about a file.
- **Sound and video you attached can be played** from the message they are attached to.
- **Settings › MCP servers.** The MCP servers your chats may be offered, how many tools each
  has and how each is signed in to. One that waits for your sign-in has a button that opens the
  instance's own sign-in page in the browser; the list is read again when you come back.
- **A new folder from inside the folder picker**, when moving, copying or saving a share.
- **A table can be shown as its text**, and as a table again.

### Changed

- **A new file is never written over another.** The instance now makes a new file only where
  nothing has that name, and says what is there otherwise.
- **Only models you can chat with are offered** in the model lists and for the assistant.
- **Nothing new is sent while the phone is locked.** Uploads, downloads and the copies for
  Share and Open with go one request at a time: when the phone locks or the app is left, the
  one under way finishes and the rest wait, and go on by themselves when the app is open on an
  unlocked phone again. The progress dialog says when it is waiting.
- **The share sheet takes files only from other apps.** A share that names something of
  LLeMbas's own storage is left out, and the sheet says so.

### Fixed

- **A chat on a model two connections serve shows the right connection.** When an instance has
  the same model on two connections, a chat, a reply and a scheduled task on the second one were
  shown as being on the first: the title, the tick in the model list, the picture, the thinking
  control. The instance now says which connection each is on, and the app shows that one. The
  line under a reply and a scheduled task's model name the connection where two share a name.
  An instance that does not say it yet is shown as before. A chat or a scheduled task whose
  connection is no longer offered shows no model rather than another connection's.

## [1.0.0-beta.12] — 2026-11-18

For what is new here the instance must be newer than LLeMbas 2.0.0-beta.14; an older one ignores
what the app adds and answers as before.

### Added

- **Dictation and Read aloud follow the chat's model.** An instance may now give a connection
  speech models of its own, used for the chats whose model is on that connection. The app says
  which chat a recording or a reading is for: the chat it is in, or -- before the chat exists --
  the model chosen for it (in the assistant, the assistant's model). Dictation into another app
  belongs to no chat and stays on the instance's default. When the chat's own speech model did
  not answer and the default did, the chat says so once, quietly, naming what answered; the
  assistant's sheet does not say it, because it may be open over the lock screen. Nothing new
  is sent while the phone is locked.

### Fixed

- **A dictation that fails says so.** When the instance refused a recording or could not be
  reached, the chat's field simply stayed as it was. Now the chat says why.
- **A refusal about speech is said in the instance's own words.** A dictation or a reading the
  instance refused showed "The server answered 502." in the chat and in the assistant; the
  instance's sentence is shown instead.

## [1.0.0-beta.11] — 2026-11-18

Needs LLeMbas 2.0.0-beta.14 for what is new here; with an older instance the app works as before.

### Added

- **Choose a folder on your computer instead of typing its path.** A new agent chat's *Folder
  on the device* opens a picker: the computer's places, then down through its folders and back
  up -- the back gesture goes up a level and closes at the top. A folder the computer will not
  open a session in says why and cannot be chosen; a folder you worked in before names the
  model you last used there. The path can still be typed, and that is what remains when the
  computer is not linked, does not answer, or runs a LLeMbas CLI too old to list its folders --
  the picker says which.
- **A new agent chat starts on the model you last used in that folder.** Once the computer and
  the folder are chosen, the model shown is the folder's usual one (the computer remembers it;
  the app keeps nothing), and it changes when you choose another computer or folder. A model
  you pick yourself stays picked.
- **Scheduled tasks have two types: Chat and Agentic.** The form asks the type first. *Chat*
  runs on your instance, as tasks always have. *Agentic* runs on one of your computers, in one
  folder there, as an agent: you choose the computer, the folder (with the picker, or typed),
  the mode (only those the computer allows), how long an approval waits, a command to watch
  (the task then runs only when its output changed), and the model -- *The folder's usual
  model* unless you choose one of your scheduling models. Editing a task says to the instance
  only what you changed, so a task's words can be put right while its computer is not linked. Agentic can be chosen only while one of your computers
  accepts scheduled work, and says so otherwise. A task's page shows its type, computer, folder
  and model; each run says where it ran and when its model was the folder's usual one, your
  default or the conversation's own.
- **Two models with the same name on different connections are told apart.** Where an instance
  serves one model through two connections, the pickers say *Name · Connection*, and the one
  you pick is the one used -- in a chat, as the assistant's model, in a scheduled task. A
  model chosen before this still finds its row.
- **`@` in the composer.** Type `@` and a few letters at the end of a message: in a chat the
  list offers your files, what was attached earlier in the chat and a web address, and a tap
  attaches it; in an agent chat it offers the files in the chat's folder on the computer, and
  a tap completes the path for the agent to read.

### Changed

- **The badge on Reports is live.** The count of unread reports in the drawer follows the
  instance while the app is in front -- a report that arrives, or one read on another device,
  moves it at once. Before, it was read only when the drawer opened.

### Fixed

- **Two quick taps on *Older* no longer end the app.** The same page of older messages was
  fetched twice and put above the chat twice. One page is read at a time now, and a message is
  never added a second time.
- **A reply whose stream ends without its last frame no longer disappears.** What had been
  written vanished until the chat was opened again. The chat is now read again at that point;
  where it cannot be read, what was written stays as it stood, with its *Stopped* or *Failed*
  line where the instance had said one.
- **Other apps' dictation sends nothing to your instance while the phone is locked.** While
  LLeMbas is the digital assistant, an app that asks Android's speech recogniser is answered by
  your instance -- until now also over the lock screen. A locked phone now uses its own
  on-device recogniser where it has one, and otherwise tells the app that no recogniser is
  available; a phone that locks while it is listening sends nothing either.
- **A thinking block you opened stays open.** It closed by itself when the thinking ended and
  the words began, and again when the reply finished.
- **Edit, Regenerate, Continue and Carry out the plan tell the instance they come from the
  phone**, as a new message always did, so a reply started that way is also written for an app
  that draws no pages.
- **The chat no longer pulls you away from what you are reading while a reply is written.** The
  view follows the reply only while you are at the end. Once you scroll up it stays exactly
  where you are -- a finger on the list ends the following at once -- and scrolling back to the
  end takes it up again. Before, the next queued turn starting, a transcript read again and a
  rotation could each throw the view to the end.
- **Older messages no longer throw the chat to its end.** Tapping *Older* keeps the message you
  were at in place, with the older ones above it.
- **The keyboard no longer covers the last lines**: opening it at the end of a chat keeps the
  end in view.
- **The assistant's sheet follows the same rule.** It pulled the answer back to its end at every
  word, also for somebody reading further up.
- **A message written on another device no longer throws the chat to its end** while you read
  further up: only a message sent from this phone does.

## [1.0.0-beta.10] — 2026-11-13

### Added

- **Assistant model** in Settings › Assistant: the model the assistant's new chats start on --
  *Instance default* (your account's default, as before) or any model of the instance. A large
  default model is slow to answer a spoken question; a quick one can be chosen for the assistant
  alone. It holds for every way in: the sheet, the wake word, Share. Picking a model in the
  sheet still changes it too.

### Changed

- **The wake word and the hands-free parts of the voice assistant are marked Experimental** in
  Settings: the wake word as a whole, and with the assistant *Start listening when the
  assistant opens* and *Keep a spoken conversation going*. They are new and have been tried on
  few phones: the wake word may miss the phrase, start by mistake, or hear you and still not
  open the assistant; listening may stop too early or too late. Typing a question and the
  microphone button are the parts to rely on.

### Fixed

- **The wake word with the screen off: the sheet showed for a moment and was gone.** A phone
  whose screen is off is locked, and a sheet opened over the lock screen asked Android to unlock
  first and closed itself when that was turned down -- which is what happens when nobody is
  there to unlock. Opened to listen (the wake word, a headset's button), the sheet now stays up
  over the lock screen and listens, and Android is asked to unlock once it has heard you: a face
  or a fingerprint sends the question. Leave it, and it stays until the screen goes off.
- **Nothing goes to your instance while the phone is locked.** Not the question, not the
  recording, not even "which models are there". With Voice input › LLeMbas the question waits on
  the phone as a recording -- the sheet says *Question heard*, with no words, and **Unlock to
  send** -- and is written down and asked once you unlock. With Voice input › Phone the phone's
  own recogniser writes it down (the recording goes wherever that recogniser sends it, as
  always) and the words are shown while they wait. No answer is shown or spoken over the lock
  screen, and an answer over the lock screen is not offered.
- **A phone that locks while the assistant is open stops there.** The screen going off stops the
  microphone and the voice at once; a question still being listened to is dropped; an answer is
  no longer read aloud on a locked phone, a spoken conversation does not go on, and the
  conversation that was on the sheet is not readable over the lock screen -- nor a failure's
  words, which may name the instance. The screen stays on while an answer is read aloud.
- **Another app can no longer put a question into the assistant.** The
  sheet's screen has to be startable by Android (the assist action, a headset's button), so any
  app can start it. A question handed from the assistant's own sheet no longer travels in the
  intent, where any app could have written one to be asked on your account (or to wait for your
  next unlock): it stays in the app's memory and the intent carries a one-time ticket. Opening
  listening, the last chat and turning the screen on are honoured only on intents the app made
  itself. Android's own headset actions still open it listening, as they must.
- The sheet no longer asks its question a second time, or loses the one that waits, when the
  phone is turned, folded or switches theme while it is up.
- Closing the sheet lets go of the microphone at once, also when it was closed in the middle of
  listening.
- Listening no longer runs to the limit after speech into a headset that gates its noise to
  exact silence, and no longer gives up as "nothing said" on someone who goes straight on after
  the wake word in a steady voice. The phone's recogniser is not given up on while it reports
  speech but shows no words yet.
- **A new assistant chat could start on the wrong model.** After *Continue the last chat*, *New
  chat* kept that chat's model instead of going back to the assistant's own; and a question
  sent the moment the sheet opened, before the instance had said which models it has, went to
  the instance's default whatever was chosen.

- **Listening went on and on in a quiet room.** With the instance's speech-to-text the sheet
  decided "somebody is speaking" and "it is quiet again" by two fixed loudness levels. A phone
  whose room noise sat above the quiet level never heard a pause, so it listened until the
  two-minute limit; and words the speech-to-text invented from silence counted as speech. Now
  the room's own level is measured from the first moment and followed all the time, and speech
  and quiet are judged against it: nothing said ends after five seconds, a question ends a
  second and a half after you stop, a click or a knock is not speech, and the limit is one
  minute. Silence is no longer sent to be written down while you have said nothing.
- The phone's own recogniser (Voice input › Phone) is asked for the same pause, and is watched:
  one that never answers no longer leaves the sheet listening for good.
- An app that uses the system's recogniser while LLeMbas is the assistant no longer waits the
  full fifteen seconds every time: it ends at the pause after speech, or says that nothing was
  said.

## [1.0.0-beta.9] — 2026-11-13

For LLeMbas server 2.0.0-beta.12 or later.

For LLeMbas server 2.0.0-beta.12 (harness spec 3.8.0); an older instance works as before.

### Added

- **Reports.** A scheduled task no longer answers into a chat: it files a report when it has
  something to tell you, or leaves a line in its history. *Reports* is in the drawer, with a
  count of the unread. The list has the unread first -- title, the task it came from, when, and
  a mark where the model called it important; pull to read it again, swipe a row one way to mark
  it read and the other to delete it (which asks once). A report reads as a page and is marked
  read when opened; **Share** hands its text to another app; **Reply** continues it as a
  conversation that stays with the report -- its bar says *Report: …*, Back returns to the
  report, and it is not among your chats.
- **Notify when** on a scheduled task's form: *Every run* (the model writes a report every
  time, also when nothing was found), *When…* (only when your own words hold; "something needs
  my attention" to start from) or *Never* (runs are kept in the task's history only). Offered
  where the instance has Reports.
- A task's runs show the run's own note -- what it found, or why it filed no report -- and a way
  to its report when it filed one. The run's working chat can still be opened from the run.

- **Last wake** in Settings › Wake word: when the phrase was last heard, what the app tried
  (the assistant's sheet, the sheet as a screen of the app, a notification) and exactly how it
  went -- opened, and after how long; Android had not connected LLeMbas as the assistant;
  Android refused, in its own words; or it did not refuse and still no sheet came -- with what
  Android itself said at that moment: whether LLeMbas was the digital assistant app, whether
  Android was really using it as its voice assistant, and when it had connected or dropped it.
  A tap shows the last five. Nothing from your account is in it.

### Fixed

- **The wake word heard you and only a notification came, though LLeMbas is the assistant.**
  The app can open the sheet from the background only through a connection Android keeps to
  the assistant app, and it threw away the reason when that was missing or refused. It now
  keeps it (*Last wake*), says in Settings when LLeMbas is the assistant but Android has not
  connected it right now -- with the way to the system's setting -- and checks that the sheet
  really came up before it counts the wake as opened; when it did not, the notification follows
  and says *Could not open by itself — tap to ask*. What makes a phone drop that connection is
  not fixed by this: the record is there to find out.
- Settings says so when LLeMbas is chosen as the digital assistant app but Android is not using
  it as its voice assistant (which Android can undo at a restart): the long press then opens
  it as an ordinary screen, and the wake word can only send a notification until LLeMbas is
  chosen again.
- The wake word stayed paused "while the assistant is open" after the sheet was left with the
  Home button, or after the assistant was asked for twice in a row.
- A report's conversation showed the line the server opens it with as if you had written it;
  such lines are a quiet note now, and that first one is left out.
- The screen is turned on when the wake word opens the sheet (with *Only while the screen is
  on* switched off, the phrase can come while it is dark).

### Changed

- **Notifications come from a report, not from a run**, on a *Reports* channel of their own:
  unlocked, the report's title and summary; on the lock screen only "New report". A tap opens
  the report; *Mark read* asks for the phone to be unlocked. A run that filed no report notifies
  nothing; a failed run still says that it failed. An instance on 2.0.0-beta.11 keeps sending
  its runs' notifications, and they work as before.
- A report the model called important arrives on a channel of its own, *Important reports*,
  which may come up over what is on screen. A report read or deleted in the app takes its
  notification away. *Reports* is in the drawer only where the instance has reports. An empty
  *When…* means the instance's own default, which the field shows as a placeholder.
- **A page in an answer is not drawn on the phone** (LLeMbas 2.0.0-beta.12 can let a model add
  HTML pages to an answer; the web and LLeMbas Desktop show them). The phone shows one quiet
  card -- *This answer has a page: …*, and where to open it -- in a chat and in a report, never
  the page's source. What you copy or share says `[page: …]` in its place. The phone's chat
  settings do not offer the switch.

## [1.0.0-beta.8] — 2026-11-12

For LLeMbas server 2.0.0-beta.11 or later. Three files now: the standard app, `-notifications` (the same app with notification summaries) and `-fdroid`.

### Added

- **Test the wake word** (Settings › Wake word): for ten seconds the row shows what the wake word
  is doing and says *Heard it* when your phrase lands, without opening the assistant -- so a
  phrase, a sensitivity and a place in the room can be tried before relying on them.

### Fixed

- **The wake word never started, on any phone.** The engine read its model out of the APK in a
  way that only works for files stored uncompressed, and they were not; the failure was swallowed,
  so the notification went on saying it listened. The model is now copied out by stream (once per
  model version, so an update that brings a new model replaces the old one) and stored
  uncompressed as well.
- **The wake word's notification told the default phrase, not yours**, each time the app was
  opened. It is now written from one place, from what the wake word is really doing.
- **Hearing the word when LLeMbas is not the phone's assistant and not on screen did nothing at
  all**: Android blocks an activity started from the background without saying so, and the app
  took the silence for success. It now posts *Heard you. Tap to ask.* on a channel of its own that
  comes up over what is on screen, and Settings › Wake word says plainly that only the phone's
  digital assistant app can open by voice over other apps, with a row that opens that setting.
- The wake word could stay "paused while the assistant is open" for good if its service ended in
  the three seconds after the word. The hold now ends by itself, whatever happens to the service.
- Turning the wake word off and on again quickly could leave "not listening" showing over a wake
  word that listened, or close the app (the service was stopped under a start still on its way).
  Stop is now the setting going off, and the service ends itself.
- A change of phrase could release the engine while the old listening loop was still using it.
  The old loop is now stopped and waited for first.
- A microphone that failed to start, or stopped giving sound, was not noticed (and one kind of
  failure kept a processor core busy for nothing). Both are failures that are shown now.
- Opening the app with the wake word on but the microphone permission taken away could close the
  app. The service is no longer started without the permission; the state says what is missing.

### Changed

- **One display with the web, Desktop and the CLI** (harness spec 3.7.0, `display.md`):
  - A reply that was stopped or failed keeps the spec's line at its end -- *Stopped: by you*,
    *Stopped: step limit*, *Stopped: budget*, *Failed: …* -- an error in the error colour, a stop
    muted. A stopped reply said nothing at all before, and a failed one showed the raw error.
  - A finished tool call says how long it took (`0.4s`, `1m 05s`, `2h 03m`) where the instance
    sends the call's time; a running or a denied call shows none.
  - Counts in the progress line are in the phone's own number format (`12,480`, `12 480`,
    `12.480`); a tool call's title that had to be cut ends in `…`; the clock is joined by the
    shared separator instead of a copy of it.
  - The approval card offers the spec's four actions: *Allow once*, *Always allow*, *Deny*, and
    *Deny, and say why*. The plan card approves together with the mode to continue in --
    *Approve, continue in Edit* or *Approve, continue in Manual* -- and *Revise*.
- With LLeMbas 2.0.0-beta.11: a reply that was stopped or failed says so with its reason after a
  reload too (the instance stores how it ended); *Always allow* is offered only where the request
  offers it; a tool call's time is the instance's own; a call without a title is named as the
  instance names its tool. The notifications build can take its own file from the instance's
  recommendation of the same release when the website's manifest names none.
- **A reply ends when it is saved, and the chat's name follows** (with a server that sends `done`
  first: LLeMbas 2.0.0-beta.11). The app treats `done` as the end -- the transcript, a spoken
  answer and a queued prompt no longer wait for a model to name a new chat -- and takes the name
  from the `title` frame when it comes.
- **Wake phrases the engine can hear.** "Hey Lembas" is gone: Lembas is not a word the engine's
  model was ever trained on, so it had to be repeated until it happened to land. The phrase is now
  a greeting and a name, each chosen in Settings › Wake word: **Hey**, **OK** or **Hello**, then
  **Assistant**, **Computer**, **Google** (Settings says a Google device nearby will answer too),
  or an ordinary name -- Victoria, Samantha, Jessica, Amanda, Olivia, Oliver, Sebastian, Jonathan,
  Alexander, Christopher. The default is "Hey Assistant", and a phrase saved by an earlier beta
  becomes it. The phrases are English whatever language the app is in, and Settings says so: the
  model knows English speech only.
- **Sensitivity** (Low, Normal, High) in Settings › Wake word: how easily the phrase is taken as
  heard, against how often it starts by mistake. Each phrase now goes to the engine with a
  boosting score and a trigger threshold (1.0 / 0.35, 1.5 / 0.25, 2.0 / 0.15; a short phrase such
  as "OK Computer" is held 0.05 stricter). These are starting values from the engine's
  documentation, not yet tuned on phones.
- The phrases' spelling in the model's token pieces is generated from the model's own tokenizer
  (`scripts/gen-wake-phrases.py`) and checked against its token table in CI, instead of written by
  hand. Elizabeth and Benjamin are left out: the tokenizer can only spell them letter by letter.
- **Notification summaries moved to a build of their own**, `llembas-android-<version>-notifications.apk`:
  the same app with the same signature, plus the notification listener. Google Play Protect
  blocked installing beta.7, most likely because an app from outside the Play Store that can read
  notifications is what it looks for; the standard and F-Droid APKs now declare no notification
  listener at all, and Settings says where notification summaries went and why. The
  notifications build installs over the standard one as an ordinary update, and back; it updates
  itself only to its own kind.
- **A smaller download.** Release APKs no longer carry the emulator's x86_64 libraries (about
  36 MB of beta.7's 98 MB) nor two libraries of the wake-word engine the app never calls.
- **The wake word says what it is doing**, in its notification and under its switch in Settings:
  *Starting*, *Listening for "…"*, paused and why (screen off, battery saver, assistant open, no
  microphone permission, or the microphone gives no sound because another app has it or it is
  switched off), or not working and why (its model could not be unpacked, the engine did not
  start, the microphone did not start) -- with the technical reason under it in Settings. A
  failure is tried again by itself, after 2 s, 5 s, 15 s, a minute, then every five minutes.
- A tap on a failure in Settings tries again at once; trouble after half a minute of listening
  well starts the waits over instead of counting on from old failures. Say the phrase and then
  leave a short pause: the engine takes it as heard once something else follows (Settings and the
  test row say so).
- A microphone permission given or taken in the system's settings is noticed when the app comes
  back to the screen.

## [1.0.0-beta.7] — 2026-11-10

For LLeMbas server 2.0 (2.0.0-beta.10 or later for phone actions).

### Added

- **Share to LLeMbas, with a say in it.** *Ask LLeMbas* in any app's share menu now opens a
  sheet over that app: what came in (the text or link, the files by name), a line for what to do
  with it (optional), and where it goes -- a **new chat** or the **last assistant chat**. Files
  are uploaded and go with the message; the chat then opens in the app.
- **A home-screen widget**: *Ask anything* opens the assistant, the microphone opens it
  listening, and the clock opens the last assistant chat. It shows nothing from your account.
- **Spoken conversations with the assistant.** Ask by voice and, once the answer has been read
  aloud, the assistant listens again -- until you say "stop" (or "that's all"), tap **End**, or
  say nothing for a few seconds. The sheet says *In conversation* while it lasts. With a
  Bluetooth headset connected, its microphone is used, so the conversation can stay in your ear.
  Settings › Assistant › *Keep a spoken conversation going* (on; it needs voice replies).
- **A wake word, if you want one** (off by default). Settings › Assistant › *Wake word*: say
  "Hey Lembas" (or one of three other English phrases) and the assistant opens, listening, over
  whatever is on screen. It listens on the phone with an open-source engine (sherpa-onnx) and a
  small on-device model; nothing leaves the phone before the word, and a notification is up the
  whole time it listens. It pauses in battery saver, while the assistant is open, and -- unless
  you change it -- with the screen off. Settings explains what it costs in battery and how to
  keep a phone's battery optimisation from stopping it. Not in the F-Droid build, which builds
  every library from source.
- **"Summarise my notifications"**, if you allow it (off by default). Settings › Assistant ›
  *Notification summaries*, plus Android's own notification-access switch, which Settings opens
  for you. Then ask the assistant about "my notifications", or tap its chip, and the
  notifications on the phone right now go with that one question -- never before you ask, never
  while the phone is locked, and the app keeps none of them.
- **Phone actions** (with LLeMbas server 2.0 and harness spec 3.6.0): a model may offer to do
  something on this phone -- set an alarm or a timer, add a calendar event, draft a text or an
  email, open the dialler with a number, start a route (with stops), add a stop, search nearby,
  end the route, open an app or a web page, play/pause/skip, switch the torch, open a settings
  panel, or run a Tasker task. A card says what will happen; nothing happens until you tap
  **Do it**, never while the phone is locked, and drafts and calls are left for you to send and
  place. The chat (and the assistant's sheet) tells the model whether it was done, declined or
  failed. Navigation goes to Google Maps or **OsmAnd** (Settings › Navigation app: whichever is
  installed, or ask); OsmAnd can also be asked where you are and where the running route goes,
  once you allow LLeMbas inside OsmAnd.
- **Code in colour.** The file viewer highlights a source file by its language (as the server
  names it), and a reply's code blocks by their fence's language: comments, strings, numbers,
  keywords, type names, and markup's tags and attributes, in the theme's own colours in Shire
  and Moria. Still read-only; a language it does not know is shown plain.
- **Launcher shortcuts** (long-press the icon): Ask LLeMbas, Speak, Last chat.
- **A headset's voice button** opens the assistant listening, when LLeMbas answers it; over the
  lock screen it asks to unlock first.

### Changed

- The Quick Settings tile always shows as ready, never greyed out.

## [1.0.0-beta.6] — 2026-11-10

For LLeMbas server 2.0 (2.0.0-beta.9 or later for schedules on a computer, the update check through the instance, pinning, folders, memory and search).

### Added

- **The app tells you when a newer version is out.** Settings › About › *Look for new versions*:
  at most once a day, when the app starts, it asks your instance which release goes with it
  (an instance older than that reads the public list of LLeMbas for Android releases on GitHub;
  plain HTTPS, no Google service, nothing about you sent) and, when there is a newer one, says so in a notification that opens the release's page with its APKs. On by
  default in a beta, off in a release. *Include betas* offers test versions too (on by default
  in a beta). **Check for an update** asks at once, in either build; the full build can then
  install a release itself.
- **Archived chats**, in the drawer under Scheduled: every archived chat, newest first. A tap
  opens one; **Restore chat** puts it back among your chats.
- **Read aloud on a reply** in a chat, beside Copy, when your instance has text-to-speech: the
  same voice the assistant answers in. Tap again (or another reply's) to stop; leaving the chat
  stops it too.
- **Pinned chats and folders** in the drawer, as on the web: pinned chats at the top wherever
  they are filed, then your folders as a tree (a tap folds or opens one, and the web folds it
  too), then the rest. A long press on a chat offers **Pin chat** and **Move to folder**; on a
  folder, **Rename folder** and **Delete folder** (its chats stay). **New folder** is beside New
  chat at the top of the drawer.
- **Search finds words inside your chats.** Typing in the drawer's search box still filters
  the titles at once; a moment later the chats whose messages hold the words follow under *In
  the messages*, with the words marked.
- **Generate images** in a chat, when your instance makes pictures: from **+** in the composer,
  the next message asks for one (a new chat can start with a picture too), and the picture shows in the reply at its own size. A tap opens
  it whole. Only pictures your instance made and keeps are drawn; nothing is loaded from an
  address a reply names.
- **Memory**, in the drawer: what models remember about you, as Settings › Memory on the web.
  A tap changes or forgets one; **Remember** adds one (in the data group you pick, when you have
  more than one). What a model wrote is marked, and shown as plain text.
- **A scheduled task that runs on one of your computers** says which, in which folder and mode,
  on its page and in each run; a run that found the computer away says *not linked now*.
- **A scheduled task that watches a web page** says so on its page (*Only when this page
  changes*, and the address), and a run that found the page unchanged is shown as *Unchanged*.
- **A scheduled task's notification shows its result.** Unlocked, it carries the task's name
  and the first lines of what it found (pull it open for more); on the lock screen only
  *LLeMbas* and that a scheduled task finished or failed, nothing from your account. **Run again** starts the task again from the
  notification, once the phone is unlocked. Needs an instance that sends these; an older one
  keeps the fixed sentence.
- **A message waiting behind a reply says how many are ahead of it** and for how long it has
  waited, where the instance tells.

### Changed

- **Allow once and Deny on an approval's notification ask for the phone to be unlocked first**
  (Android 12 and newer), so a locked phone cannot answer for you. This holds for the
  approvals a scheduled run on a computer will send too.
- **The microphone in a chat follows Settings › Voice input**, as the assistant does: with
  *LLeMbas* it records and your instance writes the words down when you stop; with *Phone* the
  phone's own recogniser writes them into the box as you speak and stops at the end of what you
  said. The setting's explanation now says it covers both.

## [1.0.0-beta.5] — 2026-11-10

For LLeMbas server 2.0 (2.0.0-beta.8 or later for the progress line, the subagent list and the new agent chat's Subagents setting).

### Changed

- **The app speaks your account's language**, the one chosen on your instance, rather than the
  phone's: a phone set to Slovak signed in to an English account shows the app in English.
  **Settings › Language** chooses otherwise -- *Same as my account* (the default), *Phone
  language*, or any language the app has, each named in itself. On Android 13 and newer the
  system's own per-app language (Settings › Apps › LLeMbas › Language) offers the same
  languages, and a language chosen there is kept as your choice.
- **Agent chats are easy to find.** A new chat's page starts with **Chat** or **Agent chat**,
  one line each, side by side. With no computer linked, Agent chat is still there and says how
  to link one -- install the LLeMbas CLI, `lembas login` to this instance, allow remote work and
  start the service, each command with Copy -- with **Check again**.
- **The assistant is a sheet over the app you are in**, not a full screen. Holding the power
  button raises it to half the height, with the app still in sight under it; drag its handle up
  for the full height, down (or Back, or a tap outside) to close it.
  - **The microphone first**: it opens listening, and the words appear as you say them. A pause
    sends them; tap the microphone to send at once, or the keyboard to type instead. (Settings ›
    Assistant can turn the listening off.)
  - **The model and the connection** at the top: the model's picture and name, the instance and
    a dot that says whether it answers; a tap picks another model, which the assistant keeps.
  - **Use screen**: when Android hands the assistant the screen (its text, a screenshot, or
    both), one tap sends it with your next question -- never without the tap. Quick actions do
    it in one go: **Summarise this**, **Translate this**, **Explain this**.
  - **Continue the last chat** the assistant made, from where it stopped; and every question in
    the sheet carries on the same chat, until **New chat**.
  - **Voice reply**: a spoken question is answered aloud through your instance's text-to-speech
    (switch it off at the top), and **Read aloud** reads any answer.
  - **Open in app** carries on the same chat in the app.
  - Why there is no wake word is said where you look for one: on stock Android only the
    assistant built into the phone may listen for one.
- **Settings › Voice input** says what each choice is: **LLeMbas** is your instance's
  speech-to-text, through the server -- the recording goes to your instance and nowhere else;
  **Phone (Google or the system's)** is the phone's own recogniser -- words appear as you speak,
  and the recording goes wherever that recogniser sends it. No Google library is in the app: it
  uses whichever recogniser the phone has, and says so when it has none.

- **What a reply is doing, in the words every LLeMbas app uses.** Under a reply being written
  the app draws the server's progress -- *Queued*, *Waiting for* a model *and why*, *Loading*,
  *Reading the prompt: 1999 / 3000 tokens (66%)*, *Thinking*, *Writing: 12.5 tok/s*,
  *Running bash: bun test*, *Waiting for you*, *Waiting for subagents*, *Compacting*,
  *Retrying in 7 s*, *Stopped*, *Failed* -- with how long it has been at it, ticking each
  second (`· 1m 05s`). The same in the assistant's sheet. A server that does not send it yet
  is shown as before. A scheduled run under way says it too (*Waiting for coder: all its
  slots are in use*). The words are your instance's, in your language.

- **Subagents, as a list**: while a reply runs with subagents, the activity sheet
  shows the main agent and each subagent -- its name, its position, what it is doing now and
  how full its context is -- with the ones that ended after them, dimmed, saying how each ended
  (*done*, *out of context*, *stopped*), and the open slots. A subagent's row opens its
  conversation, read-only. In an agent chat the Subagents setting is there too -- a new one's
  included -- and goes to the computer the chat runs on, which runs them; a computer whose CLI
  is too old to is said beside it.
- **An approval says which subagent asks** -- *Subagent parser (s1), reviews the parser,
  asks:* -- when a subagent needs something nobody in its tree may allow.

### Fixed

- **A corrected command on an approval runs as corrected.** A linked computer's approval card
  now shows its heading (*Run a command*), the command itself in the box you can change, and
  the server's reason; Allow sends your correction only when you changed it. The card names the
  subagent asking, when one does. (Pinned to the server's current `dev` contract.)

## [1.0.0-beta.4] — 2026-11-09

For LLeMbas server 2.0 (2.0.0-beta.7 or later for the Subagents setting and the panel's compaction).

For LLeMbas server 2.0.0-beta.7 (an older 2.0 server works; the app then guesses whether
subagents are offered and works out auto-compact itself).

### Changed

- **Subagents, by that name.** Everything the app says about the work a chat hands off now
  calls it a subagent -- the strip, the activity sheet and the chat's options. The team's size
  in Options is **Subagents**, Min and Max -- shown when the instance says subagents are
  offered for the chat (or, for a new chat, for the model chosen), and only up to the most the
  instance allows. When the chat's model serves one request at a time, the setting says that
  subagents need another model, on another server, named in the chat. Which model a subagent
  runs on is not a setting: it is the chat's own, unless you name another in the chat.
- **Subagents is one slider with two thumbs, Min and Max**, from 1 to the most the instance
  allows, in whole agents and with the values beside it ("Min 1 · Max 4"). The numbers count the
  chat's own agent: **1 is the agent alone, with no subagents**, and Max 4 is the agent and up to
  3 subagents. The options button says the same ("Subagents: Min 1 · Max 4").
- **The activity sheet, laid out as a side panel is on a computer**, and always one tap away:
  the button at the top of every chat (a new one too) opens it as a sheet. **Context**: how
  much of the window is used, in per cent and in tokens of the window, a bar split by what
  fills it, each part with its tokens and share, how far it is to compacting by itself -- and a
  **Compact** button that does it now. **Background tasks**: what is running -- subagents, a
  team's members and background commands -- each on a card with how long it has run and a
  stop button (which asks first); a card opens to what it was asked, its latest step, what it
  is writing and its whole conversation, and folds those working under it into "N under it".
  The finished ones are folded away under **Finished**. Then the team's **Room** and the
  **Plan**.
- **The line above the message box** says what runs in the background -- "2 running · 1 queued
  · 4 finished" -- only while anything does, and opens the sheet.

## [1.0.0-beta.3] — 2026-11-09

For LLeMbas server 2.0 (2.0.0-beta.6 or later for scheduled tasks).

### Changed

- **A new look, shaped like the AI apps people know.** The app opens on a **new chat** -- the
  model's picture, a greeting, a few suggestions and the message box -- instead of a list.
  **Chats are in the drawer** (the menu button, or a swipe from the edge): search, New chat, New
  agent chat, Files, Scheduled, then today's chats, the earlier ones and the agent chats, with
  Settings and the account at the foot. Long-press a chat there to archive it.
- **The model is the title**: its picture and name at the top of the chat; tap it to choose
  another in a sheet that shows each model's picture, what it can do (sees images, uses tools,
  its context window) and how it thinks (a Thinking switch, or its effort levels).
- **The conversation reads cleaner**: your messages in bubbles on the right, the model's answers
  full width; its thinking and each round of tools fold into small chips you can open; code
  comes in its own block with the language and a Copy button; attached pictures show as
  thumbnails; three quiet dots while an answer is being written. Under an answer: Copy and
  Regenerate. A long press on a message: Copy, Select text, Edit (yours) or Regenerate.
- **The message box** is one rounded field: **+** to attach (camera, photos, files), **Options**
  for what the model offers -- Thinking on or off or the effort level, the team's size, Plan
  first (or an agent chat's mode, and a new agent chat's device and folder) -- the microphone,
  and Send, which becomes Stop while an answer is being written.
- **Settings** are grouped lists, and link to Android's notification settings for the app.

### Added

- **Scheduled**: in the drawer. Each scheduled task with its rule in words, how its last run
  went (or that it is running now) and when it runs next, and a switch to pause it; the list
  keeps itself current while it is open. A task's page has Run now (which does not use up the
  next scheduled run), Pause, its next runs and its history: each run's status, when, the model
  that ran it -- and which one it stood in for when the first was busy -- the first lines of its
  result, or why it failed or what it is waiting for and when it tries again. **A run opens its
  result in full**, with Open its chat. A new task is said in words; the instance shows what it
  understood -- the title, the rule in words, the instruction and the next five runs -- before
  anything is saved, and says why when it could not make out all of it. Editing starts from
  the words the task was made from. **Models for scheduled tasks** (the button at the top of
  Scheduled): the models scheduled work runs on, in the order they are tried, which are free
  right now, and a tick to leave one out. Needs a LLeMbas server with scheduling (2.0.0-beta.6);
  an older one says so.
- **Notifications for scheduled tasks**, on two channels of their own (results, and failures).
  They carry no content -- the instance sends only that a task finished or failed, and which
  run -- and on the lock screen they show only the app's name and that sentence. A tap, or
  **Open**, goes to the run's result; a failure offers **Pause**, and after three failures in
  a row the notification asks whether to pause the task.
- **Screenshots of every screen on each change**: the CI run renders the screens with made-up
  data, light and dark, on a large and a small phone and with large type, and keeps the
  pictures with the run.

## [1.0.0-beta.2] — 2026-11-09

For LLeMbas server 2.0 (2.0.0-beta.5 or later for the activity panel, the Thinking switch and team
sizes).

### Added

- **New agent chat**, on the Agents tab: pick one of the devices linked right now (a computer
  running `lembas service`), optionally a folder on it, and the mode (Manual, Edit, Auto, Plan),
  and the first message starts the chat there. With no device linked, the screen says how to
  link one. An open agent chat's mode can be changed from the same chip.
- **Photos**: the attach button offers Take a photo (the camera app, no camera permission for
  LLeMbas itself), Choose photos (Android's photo picker) and Choose files.
- **Copy** a reply or one of your messages with the copy button under it.
- **Rename chat** in the chat's menu.
- **Try again** beside an error on the chat list.
- **Test builds for every change**: each push to `dev` leaves an installable APK on the CI run,
  signed with a public test key so a newer test build installs over an older one. The version
  in Settings › About carries the run's number.
- **The activity panel**: the lightning button in a chat, or the line above the message box
  ("3 agents working · 1 queued"), opens a full-screen view of what the chat is doing --
  **Context** (how much of the model's window is used, a bar and the breakdown by category),
  **Outputs** (the files the chat and its agents wrote, with lines added and removed; tap one to
  read it), **Background tasks** (every helper, command and team member as a tree, with its
  state, how long it has run, its model, its latest step and what it is writing; open its whole
  conversation read-only, or stop it after a confirmation; finished ones folded under "N
  finished"), the team's **Room** and the **Plan**. It keeps itself current while it is open.
- **Agents, fewest and most**, in the chat's chips where the model can run a team: how many
  agents the chat's team may have, its own included (1 to 4 to begin with). Set it before the
  first message or change it in an open chat.
- **Model pictures**: the model picker and the chat's title show each model's picture from the
  instance, or its initial where it has none.

### Changed

- A beta (`vX.Y.Z-beta.N`) is published on GitHub as a pre-release by itself.
- **The chat list is read again whenever you come back to it**, from a chat or another app, so a
  new chat, a new title or a finished reply shows without pulling to refresh.
- **A reply being written stays in view**: the chat follows it to the end, unless you have
  scrolled up to read, and picks up again once you scroll back down.
- **An instance that cannot be reached says so in one sentence** -- no network, an address that
  only resolves at home, a server that is down -- instead of a raw network error, everywhere:
  sign-in, the chats, a chat, Files, the viewer, the assistant and Share.
- The effort chosen for a **new** chat is now sent with its first message (it was lost until the
  chat existed).
- **The effort control is the model's own**: none for a model with one level, a **Think before
  answering** chip that switches thinking on and off for a model that offers exactly that, and
  the effort picker for more levels. "Off" is offered only by a model that can really switch
  thinking off. A chat started without a choice starts at the model's start level.
- Requires the beta.5 `/api/v2` of LLeMbas 2.0 for the panel, the team size, the Thinking switch
  and the pictures; against an older 2.0 beta the app keeps the effort picker and the jobs chips.
- The agent mode "Manual" is translated, and "Plan" no longer reads as a price plan in German,
  French and Hungarian.

### Fixed

- **A message that could not be sent is not lost**: its words and attachments go back into the
  composer, with the reason.
- Leaving a chat while a reply was streaming could show a "cancelled" error on the next one.
- When the server refused the stream of a reply (the chat deleted elsewhere, the sign-in
  revoked), the half-drawn reply stayed on screen; the chat is now read again.

- **Pinned to LLeMbas server 2.0.0-beta.4**: the contract, the theme and the strings come from that
  release. Nothing a person sees changes; the server's API is the same as in beta.1.

## [1.0.0-beta.1] — 2026-11-03

For LLeMbas server 2.0, and only for it.

### Added

- **The file viewer.** When the model shows a file (the `show` tool, in a chat or from a linked
  device), the reply carries a card with the file's name and path; Open shows it full screen,
  read-only, at the line it named. Markdown is rendered with the same limits as a reply (no
  images, no HTML, links open in the browser for http, https and mailto only); code and text are
  numbered lines; a long Markdown file is shown as text. **HTML is never rendered in the app**:
  it is shown as its source, and "Open in the browser" opens the web viewer, which draws it in
  its sealed frame. Copy takes the whole file.
- **Files**: the person's own files, read-only, from the folder button beside Settings. Browse
  the tree as the web UI's explorer shows it (folders first, back goes up one), and open a file
  in the same viewer as a shown one, under the same rules. A file the server does not hand over
  as text -- an image, a binary, anything over 1 MB -- says why, and offers the web UI's viewer.
- **A server older than 2.0 is refused** with a sentence, at sign-in and for an instance signed
  in to before: the device-link protocol must be 3 or newer, and the app API 2.

### Changed

- **The server's contract is pinned to LLeMbas 2.0** (`dev`): no canvas, chats without knowledge
  bases. Theme and strings are generated from the same commit; `gen-strings.py` takes a server
  ref, as the other two scripts do. Selected text uses the web UI's `--selection` tint.
- **The app reads app API 2**, the server 2.0's: a server that still says 1 (a 2.0 build from
  before the show route and the files) is refused as too old, one that says 3 as too new.
- **A shown file is fetched from the server's own route**, `GET /api/v2/chats/{chat}/show`
  (`?node=&version=` for a file in the tree, `?shown=` for a device's copy), and a file that is
  not text says so in the server's words. The contract now carries the server's `show` cards and
  the files routes, and the tests read those instead of a hand-written card.
- CI also runs on pushes to `dev`.

### Removed

- **The Reports notification channel**: LLeMbas 2.0 has no reports. The channel is deleted on
  first start.

## [0.1.0] — unreleased

The first version: a native client for a LLeMbas instance (server 1.7.0 or newer), and the
phone's digital assistant.

### Added

- **Sign in by device code**, as the LLeMbas CLI does: type the instance's address, approve the
  code in the browser. The token is sealed with a key in the Android Keystore. Several instances,
  one in use at a time.
- **Chats and agent chats**: the list (archive by swiping), a chat with its reply streaming in --
  thinking, tool calls with their output behind a tap, edits, steered messages -- the plan, the
  background jobs, stop, edit, regenerate, continue, carrying out a plan, the model, effort and
  Plan mode. Attachments from the phone, and dictation through the instance's speech-to-text.
- **Cards**: approvals (once, always, deny with a reason, a corrected command), questions and
  plans are answered in a sheet. First answer wins -- on the phone, the web page or the device.
- **Notifications through UnifiedPush**, with no Google services: a finished reply, a card
  waiting with nobody watching (an approval can be answered from the notification), a report.
- **The digital assistant**: choose LLeMbas under Default apps › Digital assistant app, and
  holding the power button (or the assist gesture) opens a sheet over whatever is on screen.
  Ask by typing or by voice; a spoken question is answered aloud. "Include screen" sends the
  screen's text, or a screenshot, with the question -- off until turned on. Over the lock screen
  it asks to unlock before sending anything. Also a Quick Settings tile and an "Ask" shortcut.
- **Share to LLeMbas**: text, links, pictures and files from any app start a chat.
- **Moria and Shire**, generated from the server's own design tokens; nine languages.
- **Updates itself** from llembas.eu (the `full` build); the `fdroid` build leaves that to F-Droid.
