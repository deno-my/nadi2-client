# Design system

The look of every graphical app comes from one Compose theme and one set of components in `shared/ui`. Screens use them, not raw colours, sizes or Material components.

| Where | What |
| --- | --- |
| `ui/theme/Nadi2Tokens.kt` | Colours (light and dark), brand colours, radii, layout sizes, spacing, motion |
| `ui/theme/Nadi2Type.kt` | The type scale, touch and desktop, in the bundled Inter typeface |
| `ui/theme/Nadi2Dimens.kt` | Component sizes that differ between touch and desktop |
| `ui/theme/Nadi2Theme.kt` | `Nadi2Theme { }`, `Nadi2Theme.colors / type / dimens`, elevation, shapes |
| `ui/theme/BubbleColors.kt` | The colour of your own message bubbles |
| `ui/components/` | Avatars, buttons, fields, lists, bars, messages, composer, controls, settings, sheets and dialogs, states |
| `ui/icons/Nadi2Icons.kt` | Lucide icons as Compose vectors, stroke 1.75 |

## Touch and desktop

`Nadi2Theme(formFactor = ...)` picks one of two sets of type and component sizes: `TOUCH` on Android and iOS (iPad included), `DESKTOP` on macOS, Windows, Linux and the web. The default comes from the platform. The form factor also picks the light palette: the phone has the merged set below, the computer has it with a grey page and window (see [The computer's light palette](#the-computers-light-palette)). Dark mode is one palette, `DarkColors`, on every device, so a phone and a computer cannot drift apart.

Touch: body 17/22, rows 52 tall with 52 avatars, 44-point targets, 51×31 switches, pill buttons 48 tall. Desktop: body 14/22, words in controls 13/18, rows 62 tall with 44 avatars on a 320-wide sidebar (34 tall with 26 when compact), pinned chats with 48 avatars, search fields 34 tall with 10-point corners, 28-tall buttons, fields and icon buttons with 6-point corners (24 for a small button or a menu row), 32×18 switches. Dialogs on a computer have 12-point corners and 16 of padding. Text is not tracked in, but for large titles.

## Colours: one merged set

The design tokens have a phone palette and a Mac palette. The apps start from one set for both, in light and dark; in light mode the computer then swaps in a grey page and window (below). Each token takes the phone's value unless the Mac's reads better on both:

- **Text is a soft near-black**, not black: foreground `#26282C` on light and a soft near-white `#E3E5E8` on dark. The quieter greys are muted foreground `#555A63` / `#A4A8B0` and faint `#676C75` / `#8E939D`. They are solid colours, the same on every background. Faint has 4.5:1 on the page, cards, bubbles, dialogs and the open chat's row, and muted has about 1.3 times the contrast of faint, so the two stay apart. A placeholder on a `secondary` or `accent` fill takes muted.
- **Primary fills stay strong**: `#111214` on light, `#F2F3F5` on dark, as on the Mac.
- **The page is off-white**, `#FAFAFB`, and `#17181A` on dark; a computer's light page is greyer (below). The light selected-row fill is the text colour at 6%, which still shows on it.
- **Fills, separators, fields and status colours come from the phone**: secondary, accent, input, overlay, the system blues, greens and reds.
- **Your bubble in a group chat is neutral grey**: `#EBEDF1` on light (Mac) and `#5C5C5C` on dark (phone).

| Token | Light | Dark |
| --- | --- | --- |
| background | `#FAFAFB` | `#17181A` |
| dialog | `#FFFFFF` | `#1E1E1E` |
| foreground | `#26282C` | `#E3E5E8` |
| card | `#EFEFEF` | `#222326` |
| popover | `#FFFFFF` | `#222326` |
| glass fill / stroke (round buttons, a phone's search field) | `#FFFFFF` / `#14141416` | `#202124` / `#FCFCFC1F` |
| composer fill / stroke | the glass | the glass |
| bot bubble | `#F1F1F3` | `#1D1E21` |
| peer bubble / file card | `#F1F1F3` / `#EFEFEF` | `#222326` |
| board card (an item on the Kanban) | `#FFFFFF` | `#1D1E21` |
| board column (computer) | `#F1F1F3` | `#101113` |
| search fill | `#7676801F` | `#78788052` |
| primary / on primary | `#111214` / `#FFFFFF` | `#F2F3F5` / `#111214` |
| primary hover / disabled | `#2A2C32` / `#11121426` | `#D6D8DD` / `#F2F3F521` |
| secondary | `#7676801F` | `#7676803D` |
| chat user (groups) / text | `#EBEDF1` / `#26282C` | `#5C5C5C` / `#FFFFFF` |
| muted | `#F1F1F3` | `#222326` |
| muted foreground | `#555A63` | `#A4A8B0` |
| faint foreground | `#676C75` | `#8E939D` |
| accent | `#78788029` | `#78788052` |
| destructive (text) / fill | `#B51721` / `#D93A40` | `#FF9592` / `#D93A40` |
| border | `#14141414` | `#FCFCFC14` |
| input | `#3C3C434A` | `#54545899` |
| ring | `#6C6C70` | `#3B82F6` |
| sidebar | `#F7F7F7` | `#1E1E1E` |
| sidebar accent (selected row) | `#26282C0F` | `#2B2B2E` |
| sidebar hover | `#78788029` | `#232325` |
| card outline | `#14141414` | `#2C2C2E` |
| rail (the window) / rail accent (computer) | `#EDEDED` / `#DCDCDE` | `#0F0F0F` / `#2B2B2E` |
| pane divider (computer) | `#EAEAEC` | `#262628` |
| link, working status | `#0C64C1` | `#459FFE` |
| menu highlight (computer) | `#0C64C1` | `#0C64C1` |
| success (text) / fill | `#006A3C` / `#007041` | `#4BAD70` / `#3FA266` |
| warning | `#7F5303` | `#DB941E` |
| unread dot | `#006CEB` | `#006CEB` |
| working dot | `#3FA266` | `#3FA266` |
| usage ring green / amber / red | `#178F4A` / `#B86A00` / `#E8222D` | `#31CF76` / `#FF9412` / `#FD2F3B` |
| usage ring track | muted foreground at 15% | muted foreground at 15% |
| default star / edge | `#FDC700` / `#F0B100` | `#FDC700` / `#F0B100` |
| overlay | `rgba(0,0,0,0.19)` | `rgba(0,0,0,0.28)` |
| page tile / edge / line | `#ECECEE` / `#DADADD` / `#A1A1A6` | `#343434` / `#414141` / `#626262` |

Status words (`success`, `warning`, `destructive`) stand on the page or on a tint of themselves of at most 14% (12% for red), and have 4.5:1 on both in every palette; a test holds them to it. A white thumb or tick stands on `successFill` or `destructiveFill`. The marks on a picture are one red in both themes, `MarkRed` `#E91D19`, on the screen and in the picture that is sent, and their white numbers have 4.5:1.

Brand: accent `#3DDC97`, ink `#0B0B0F`. The colours a bot can be given are the 16 of `BotColor`, or any other `#RRGGBB`; violet `#A97EFE` is that of a bot with none saved. The server stores these values and a bot's body has them as they are. What goes with a bot, such as your bubbles and its name, is calmer (`softBotColor`): the same hue with 83% of its strength and a little darker, so violet `#A97EFE` gives `#8F6FD6`. White stays white.

The composer is one solid colour on every device, light and dark: nothing under it shows through, and it has no blur. It has the fill and hairline of the round buttons and of the search field in a phone's top bar (`glassFill`, `glassStroke`), and no palette sets its own. A computer's window under 700 wide has the phone's chat list, so it has them too. In dark mode these and the bot's bubble are a little darker than cards, nearer to the page. A pressed round button dims its icon to 60%. The iOS share sheet draws its search field as `searchFill` looks on a dialog, `#3B3B3E` in dark mode, from its own copy of the colours.

The icon in a Mac's menu bar is the logo's line, without its tile (`drawIcon` in the desktop app's `TrayNotifier.kt`), as large and as heavy as in the current Mac app. It is 18 points, drawn for screens of one and two pixels a point, and the menu bar colours it. The tray on Windows and Linux has the same icon in the brand's violet, `#6366F1`, which shows on a light and a dark taskbar.

## The computer's light palette

On a computer (`Nadi2FormFactor.DESKTOP`) `Nadi2Theme` uses `DesktopLightColors` in light mode: the set above with these changes, measured from screens we like. The page is a soft grey and what is read or typed in stands on it in white: the bot's bubble, a bubble between two bots (`peerBubble`), a file's card (`fileCard`), the search field and the composer, with no outline round the bubbles. Inside a bubble between two bots a card has the page's colour, so it stands out from the white. Dialogs, menus and popovers are white too, so a search field in one takes `accent` (`searchFillInDialog`). The fills, outlines and quieter greys are a step darker than the phone's, to show as well on the darker page and on the selected row.

| Token | Light |
| --- | --- |
| background (the page and the chat list) | `#F3F3F5` |
| rail (the window) | `#E5E5E8` |
| rail accent (the chosen icon) | `#D9D9DC` |
| card, muted, board column | `#E9E9EC` |
| muted foreground / faint foreground | `#52575F` / `#646972` |
| working status / dot | `#0A5AB0` / `#2F8A54` |
| pane divider | `#DEDEE0` |
| card outline (settings and bot profile groups, and the lines between their rows) | `#E2E2E4` |
| sidebar accent (selected row) / the time on it | `#DADADB` / `#5B6069` |
| sidebar hover | `#E8E8EA` |
| chat user (groups) | `#DFE1E7` |
| page tile | `#E3E3E6` |
| bot bubble | `#FFFFFF` |
| peer bubble, file card | `#FFFFFF` |
| search fill | `#FFFFFF` |
| composer fill / stroke | `#FFFFFF` / `#14141416` |

The selected segment of a segmented control is `primaryForeground` (white) in light mode, so it stays white on the grey page.

## Your message bubbles

In a chat with one bot, your bubbles take a calmer shade of the bot's colour (`userBubbleColors`). The text goes by contrast, not by the colour's name, so custom colours follow it too, in light and dark. Where white has less than 3.5:1 on that shade, the fill stays as it is and the text is near-black (`DarkInk`, `#0B0B0F`): green, orange, cyan, yellow and grey, all over 5:1. Otherwise the text is white, and the fill is darkened in small OKLCH lightness steps only until white reaches 4.5:1: violet, blue and pink a little, brown and red not at all. Links, quoted passages and their buttons take the text's colour, and what stands behind selected and found words moves the fill away from it. In a group chat, and for a white bot or one with a photo, your bubbles are the neutral grey `chatUser`. Bot replies sit on `botBubble`, which is `muted` on a phone and white on a computer in light mode, and darker than `muted` in dark mode.

## Radii, spacing, elevation

Radii: 6 marks, 8 controls, 10 insets, 12 rows, 14 cards, 16 grouped settings, 18 bubbles, 20 dialogs, 22 composer, 14 page cards, 28 sheets. Spacing steps: 2, 4, 8, 12, 16, 24, 32. Hairlines are 1 point in `border`. Menus and dialogs cast a soft shadow (24 blur, 8 down, 14% black on light, 45% on dark); the selected segment a small one (2 blur, 1 down, 8%).

## The computer's window

The window is `rail` grey (`#E5E5E8` / `#0F0F0F`). Chats, the Space's settings and the account's settings are each one split panel on it (`SplitPanel`): the left pane (the chat list, or the sections), a 1 point line in `paneDivider` (`#DEDEE0` / `#262628`), and the right pane (the chat, or the section's page). The line can be dragged to resize the left pane from 220 to 420 points, never past 45% of the window; a double-click puts back the default (320, for the chat list and for the sections) and saves no number, so the pane follows the default from then on, and Chats and Settings each remember their width. Collapsing the chat list leaves the right pane filling the panel; the Bots icon always brings it back. The lists of pages, the boards and the sections of both settings collapse the same way, with the same button and shortcut, and their icon brings them back. The chat list, the pages, the boards and the sections each keep their own choice. Each section has its icon before its name (`SectionsSidebar`), 16 with a gap of 10, in the name's colour, starting under the panel's title. A Settings page is centred in its pane (`SettingsPageWidth`): 680 wide when there is room, and Usage 990, with the same space on its left and right; as the window narrows that space shrinks to 32 on each side, then the page shrinks to 480, and a pane narrower than that scrolls sideways. Its groups are outlined in `cardOutline` with no fill, rows parted by the same line. Panels (the split panel, a Coming soon page, the inspector) are `background` colour (`#F3F3F5` on a computer in light mode), 12 radius, no outline, 8 apart and 8 from the window's right and bottom edges (`Modifier.panel()`, `Nadi2Radius.panel`, `Nadi2Layout.panelGap`). The strip across the top is 44 tall (`WindowStrip`) and the icon bar 52 wide, icons only, each named in a tooltip.

The strip says what the page is of. With several Spaces it has their tabs, in the same place on every page of a Space, and the open chat's name and buttons are a bar 44 high on the chat (`ChatBar`). On the account's settings and on Shared with me it says "Your account" and while the chats are searched "All Spaces", because neither is of one Space. With one Space there are no tabs, and the chat's name and buttons are in the strip. The end of the strip stays free, to drag the window by.

The icon bar has two groups with a short line between them: the places of the shown Space (`RailTopItems`: Bots, Pages, Artifacts, Boards, Plugins, Usage, Space settings) and what is the person's own (the subscriptions' rings, Shared with me, Settings, the picture). Pages and Shared with me (`PagePlaces`) are there only with a server that lists them (`pagePlacesOn`); an iPad's bar has neither. The place the keyboard is on has an outline of 2 in `link` (`keyboardOutline`), as the rows of Pages have; a click draws none. In a low window the first group scrolls.

## Usage rings

A linked AI subscription with limits has a ring for each of its two shortest ones around its logo (`LimitRing`), the longer one outside. A ring is as long as what is left, from 12 o'clock, and only its track when nothing is; a red badge with "!" then says so. It is green from 30% left, amber below that and red below 10%, by the rounded number written beside it and never by the provider. The bars in the hover card, the phone's sheet, the account menu and the Usage page (`LeftBar`) take the same length and colours from the same place. In light mode the three colours have at least 3:1 on the rail and on white; a test holds them to it. They are for shapes, not words. On a computer each subscription has its rings above Settings in the icon bar. On a phone one button left of plus has one or two, and from three on only the one closest to its limit and how many more there are.

Limits are read when the home opens, when the app comes back to the front, every five minutes there and shortly after a reset (`UsageViewModel.followLimits`). A number goes once its reading is 30 minutes old or its reset has passed. One that cannot be read shows nothing, never 0%.

## Spaces and sections

Every page but the account's settings and Shared with me shows one Space, the same one on all of them. Its tabs (`SpaceTabs`, `HomeSpaceTabs`), one for each Space with the number of its unread chats, are in the strip of a wide window. A phone has the shown Space's name in the middle of its top bar instead, with a menu of the same Spaces (`SpaceSwitcher`). Either changes the Space and stays on the place. What was read of the Space before goes at once, and an answer for it that comes late is dropped. "All", for someone in several organizations, is only on the chats.

With several Spaces, search fields and empty pages name the one they are of ("Search files in Work", "No files in Work yet"), and the search of the chats says "Search all Spaces". One Space has no tabs and no name on top, and its name is only in its own settings: a page that shows words for a Space takes both forms (`spaceWords`).

A Space's settings and the account's are two places. The first (`SpaceSettings.kt`) is titled after the Space, with what everyone in it shares and then what only this person sets there, which says whether it is the same as the account's. With one Space the title is "Space settings", and the second group is only there for a setting the Space already has of its own. The account's settings hold for every Space, this device and the organization. Neither changes the other.

A tab is at most 220 wide on a computer and cuts a longer name. Tabs that do not fit scroll sideways; the edge fades and says how many unread chats are out of view, as `+8`. On a computer Command 1 to 9 (Control elsewhere) shows a Space, which only the tab's tooltip says. A snoozed chat does not count as unread.

While there are words in the search field, what they find takes the place of the list, under the name of each Space it is in (`SearchResults`). A chat looks as it does in the list; a message, file, link or routine is a row like it, with what it is where the time would be. A group is found as a bot is: by its name, and by its messages, files and links, which open in the group. The words found are in bold. A phone has a row of filters (`FilterPill`) over them.

Inside a Space the chats stand under their sections. A menu's actions are only there when the server has their route: the app reads `GET /openapi.json` (`ServerRoute`) and leaves out what the server cannot do.

## Needs you

A bot that waits for the person is told with a hand and the words "Needs you" in `destructive`, in every place: the chat's row, the notice under a chat's header, the button over the chats, routines, Plugins, the iPhone's widgets and its share sheet (`NeedsYouLook`). Unread stays blue, and a row can be both. The number on the button counts cards, not chats, in `destructiveFill`. The button is right over the chats, under the search row on a computer and under the top bar on a phone. It stays there while the pinned chats and the sections scroll under it, and leaves no gap when nothing waits. A dot of that colour on Bots, and on Back on a phone, says that something waits in any Space. The tab of each Space with something waiting has it too, between its name and its unread number, as does "All", and the arrow over tabs out of view. On a phone the menu of the Spaces has it on each of them, and the name on top has it for a Space that does not show. A pinned chat has it at the top right of its picture (`NeedsYouDot`), under the same rule as the words in a row. An account in Plugins that needs a sign-in or does not work has the hand and the red on its own page as in the list. `warning` is for what may go wrong, not for this.

## A phone's pages and Settings

A phone's home has two bars, the same on every place, and the place shows between them. A window of a computer or an iPad under 700 wide has them too.

At the bottom, over the home indicator and under a hairline, is the row of places (`PhonePlacesRow`): Bots, Pages, Boards, Plugins, Artifacts and Settings, which are those of the Space. The row has an order of its own (`PhonePlacesInOrder`), not that of a computer's icon bar. Pages is left out with a server that does not list pages (`phonePlacesOn`). A new place without a screen for a phone goes in `PlacesWithoutPhoneScreen` until it has one. Each place is an icon of 20 over its name, 60 high and at least 44 wide; the chosen one has a pill of 46 by 28 in `accent`. They are all equally wide where every name fits in that. Where one does not, as with large text, each is as wide as its own name in the weight of the chosen one, with 2 at each side, and the room left over is shared out evenly (`placeWidths`). So all six fit from 375 wide with the app's largest text, in English and Malay, and choosing one moves none. Where even that is too wide, the row scrolls. Nothing moves it: the keyboard covers it, and a call's bar, the first steps and a notice stand over it. A chat or a page over the home covers it.

On top (`PhoneTopBar`) are the person's picture, the name of the Space, a search button and the plus button, whose menu begins with what the place can make. The name is in the middle of the screen, or as near to it as the buttons leave room for, and a longer one is cut. A press on it opens the menu of the Spaces under it, each with its icon, its unread number, its red dot and a tick on the one that shows. One dot beside the name tells of the Spaces that do not show: the red one when something in one waits for the person, or else a blue one when one has unread chats, and never both. With one Space the middle is empty. The bar names the Space, so only the settings of an only Space have a title.

The search opens in the place of the top bar (`PhoneSearchField`), with the keyboard, and a cross closes it and forgets the words. It searches what the place has (`OffersSearch`), and says what that is, also on its button for a screen reader. A place with nothing of its own to search, as the Space's settings, has the search of the chats of every Space, and what is found covers the place. What is found has a scroll position of its own, so the place is where it was once the search ends. The system's back closes it too, and so does another place.

A place that a chat leads to is a page over that chat instead, with a way back to it.

A phone's pages are a stack (`PhonePages`): the place, then the archived chats or a chat, then a bot's profile. A page slides in from the right over the one before, which moves 70 points aside and darkens by 10%. The back button or a swipe from the left 32 points of the screen leads back, and the page follows the finger: past half way, or with a flick, it goes. A swipe that starts elsewhere belongs to what is under it. On the chat list itself the edge is the row's own. With Reduce Motion pages change at once, and still follow the finger.

The button at the top left of the chat list shows the person's picture, or the first letter of their name until the server has a picture to give (`Account.pictureUrl`). It opens "Your account" (`PhoneSettingsSheet`), a sheet over the place that stops 8 points under the status bar and closes with the cross or a swipe down. Its sections are those of a computer (`settingsGroups`), and their pages are a `PhonePages` stack inside the sheet. A section is there once the server has its routes. Someone in several organizations chooses between them above the sections (`Organizations`); a computer has them in the menu at the picture.

A section with pages of its own is a `SettingsArea`: it gives its open pages, and a phone slides each in while a computer shows the last one with a way back. It hears when it comes into sight, to read again, and when it goes, to drop what should not stay. The Vault uses that: a saved value shows only after the person confirmed who they are, goes after 30 seconds or when the page closes, and is never written to a log or kept on the device.

## Signing in and the first steps

The pages before the chat list use `components/Forms.kt`: `SkyCard` (the card on a computer), `FormField`, `FormButton` (50 high on touch, 42 on a computer), `FormLink` and `ErrorLine`. `SignInSky` draws the sky behind them from `Nadi2Sky`: clouds and a sun in light, stars and a moon in dark. On a phone only the sign-in pages have the sky; on a computer the first steps have it too. While a phone's keyboard is up the clouds and the sun go, as the page moves up to where they are, and sending the form puts the keyboard away so an error under the button can be read.

## Menus and dialogs

`MenuRequest` describes a menu once; a computer draws it at the pointer, 188 wide with a second menu beside it, and a phone draws it as a card 262 wide that goes to the second menu in place. Groups are parted by a line, the choice in force has a check, and one that deletes for good is red. `ConfirmDialog` asks before archiving, clearing and deleting. `NameDialog` asks for a name. A group in the chat list has the menu a bot has, without Edit profile, Duplicate and Archive. Only who may delete a group sees Clear conversation and Delete, as both take something from everyone in the Space, and the questions say so.

The bots of a group are picked in rows with a round check (`GroupBotChoices`): New group chat and Add bots use the same ones, a sheet on a phone and a dialog on a computer (`GroupFormHost`). The rows keep their places while the form is open. A bot with restricted access is grey, stands last and says why it cannot be picked; at 10 bots the others cannot be picked either. Group settings (`GroupSettingsPane`) stands where a bot's profile does: beside the chat on a computer, a page on a phone. A group and a bot at work look the same there as in the list: the green dot, and "Working…" in blue. What the server has no route for is left out: then the name and the bots can only be read.

On a computer a message's buttons stand beside its bubble while the pointer is over it: Reply, then the "..." of its menu, 28 square and 6 from the bubble, and past them the time of day in footnote size. They are level with the message's last line, 7 over the bubble's bottom edge, and in the middle of a bubble of one line. That bubble is the one with the words: reactions, pages, pictures, cards and files stand under it. The time has no part in the layout, so no bubble moves for it, and is over the buttons where the chat is too narrow; beside one line the buttons then go down to the bubble's edge. The menu opens under the "...", or over it with no room below, and at the pointer from a right-click. Text selected with the mouse has a Quote button over it (`SelectionQuote`). On a Mac two fingers to the right on the trackpad answer the message (`TrackpadSwipe`); a mouse never swipes. A phone has Quote in the menu and swipes both ways.

The last row of an open chat is always as high as the row for the bots at work (`workingRowHeight`), also while it says nothing. It is 6 points under the newest message (`WorkingGap`) and 12 over the message box, on every device, so 44 points stay free on a computer and 48 on touch. In a group each bot at work has a line of its own there (`WorkingRows`): its avatar with the green dot, its name, and the same words as in its own chat. The first line uses the room that is always kept, so only a second bot at work moves the chat. A reply being written and the saved one share one layout (`BotColumn`). `ChatFramesUiTest` looks at every frame of a reply, on a Mac's and an iPhone's size: whatever changes a row there must not move the others.

A quoted passage in the composer (`CiteTextField`) is a chip in the bot's colour at 15%, 22 high on a computer and 26 on touch, its label on the words' own line. A press opens the passage over it, with Show in chat and Remove. In a sent bubble each passage is one line with the quote mark, opened by a press, and its comment stands under it. What a sent message answers stands over its bubble (`AnsweredQuote`): the arrow, the small picture and the words are one button that shows that message, as Show in chat does.

The model button (`ModelChip`) starts with the logo of the company that makes the bot's model, 14 on a computer and 16 on touch. Every row that names one model draws the same logo with `ModelLogo`: the model picker (16 on a computer, 20 on touch), backup models, model roles, an organization's models, the first steps and a phone's usage by model. Who runs the model or pays for it does not matter, so a model on Nadi Bot Credit or through OpenRouter has its maker's logo. `ModelMarks.ofModel` finds the maker as the web app does: by what is before the slash in the model's id (`anthropic/...`), else by the start of its label ("Anthropic: ..."), else by its provider. The label of a model on the person's own server does not count. The mark has its own colours, or `foreground` when it has none. Where the maker is not known or has no artwork, only the router is known, or the model is not known yet, the `Cpu` icon stands in the same room, so the button does not get wider when the logo comes.

An account has a logo of its own (`accountLogo`, drawn by `AccountMark`): the coin for Nadi Bot Credit, else the provider's mark, OpenRouter's included, or its first letter. The coin stands for the account only, never for one model.

The list for `/` and `@` (`ComposerPicker`) lies over the composer and is as wide. It never takes the focus. On a computer the row the keys or the pointer are on is white on blue; a phone lights none. `@` lists the bots of the chat's space with their avatars, and then the apps. In a group it lists "Everyone" first, then only the bots of that group, then the apps. Everyone puts `@everyone` in the message in every language, as that is the word the server reads as all bots.

A picked bot's name is in its own colour in the composer on a computer, lighter in dark mode until it has 4.5:1 with the box (`readableOn`), and in the link colour on a phone. In the sent message (`namedBots`) it is a pill in the bubble's text colour at 15%, with the avatar at 15 and the name in medium weight; a phone leaves out the "@".

## Dictating

While a message is dictated, the row under the message box holds only a cross to throw it away, the loudness, a square to stop, and Send. The loudness is 3 point bars, 3 points apart and at most 20 tall, with the newest at the end; a place not reached yet is a dot, so an open microphone shows in silence too. After the square a spinner stands in its place until the words are there. Send stops, writes the words and sends them.

## Pages and videos

A saved page is a card in the chat (`PagePreviewCard`), up to 560 wide, with the top of the page over a footer with its icon, title and time. The preview is 630/1200 of the width high; the page is laid out at the card's width divided by 0.75 on a computer and 0.6 on touch, and fades out at the bottom while there is more. On a computer the wheel scrolls it, down to 1200 points; on touch it does not scroll. While it loads, grey shapes hold the card's final size. Pages are light in both themes for now. The preview is a picture: `PagePreviews` draws the page once in a web view out of sight and keeps the last 24. The web, Windows, Linux and Intel Macs have no preview, and the card is one line (`PageCard`).

On a computer a page opens at the right of the chat, which narrows to 380, with Pin, Comments, Share, "..." (Print, PDF, Download), full size and close in a bar that is 44 high with the line under it; with no room for both it covers the chat. On a phone it takes the messages' place, with the composer still there. The page is drawn by the system's web view with no session of the app's (`PageWeb`). On a Mac that view lies over the window, so anything drawn over the page must call `CoversNativeViews`. The page then stays in sight as a picture of itself. Share and Comments open under their button on a computer and in a sheet on a phone, whose bar has Comments and "..." with Pin and Share in it.

A chat's board (`DockedBoard`) stands in the same place, and the two share the panel. The bar over a chat ends at the line between them (`LocalChatBar`), and the panel's bar starts at the top, as high as the chat's (`PanelBarHeight`), so there is one bar less. The bar has the board's icon and name with a small arrow, which opens the other boards of the Space in a list 312 wide (`BoardPicker`), then full size and close. Under it are the views, the search and "New item", and the board with 16 at the sides and Kanban columns of at least 264. An open card takes the board's place, up to 600 wide in the middle, with a way back in the bar. With a page open in the same chat both are tabs 30 high in the bar (`DockTabs`), each with its own close. A profile, a computer, a side chat or a helper's work takes the panel for as long as it is open. The line between can be dragged: the chat is 380 wide at first, never under 320, and leaves 320 for the panel.

Each chat keeps its board on the device (`ChatDock`, `KeptDock`) until its close button is pressed, and nothing opens by itself. A board that is deleted or can't be seen any more says so and leads to the others. The row in the chat (`BoardRow`) is 44 high and up to 520 wide, 52 high on a phone, and stands under what the bot said in that run; a board that already stands beside the chat has none. The server does not say which board or card a bot changed, so the app finds those that were changed while the bot's call ran (`BoardWork.kt`). The board scrolls to that card as little as it takes to show all of it (`BesideChat`), but not while a card, a menu or the search is open or the pointer is down, nor for 5 seconds after the person last did something there. The green dot is only on a card the bot added in a run that still goes on, as the server names the bot of a new card only. On a phone the board lies over the chat, with the bot's name leading back, the board's name opening the list as a sheet, and only "New item" at the bottom.

On a computer the pages of the shown Space are a place of their own (`PagesPlace.kt`): the list at the left, 320 wide, and the open page beside it in the same view as beside a chat, without the close button. The list has the title, the search ("Search pages in Work"), and a row for each page, the pinned ones first in the sidebar's order and then the newest. The server searches, 250 ms after the last key, and lists 30 at a time; more load at the end. A row is 48 high: a tile of 30 with the page's own icon in white on its colour (`PageIcons`, `pageColors`), the title, and under it who made it and when, with a pin at the end of a pinned one. A list at its top stays there when a page moves above the first one. Its menu has Open, Share, Pin and Delete; Delete asks first. No page opens by itself. Each Space has its own list, search and open page (`PagesPlaceModel`), so a page never shows under another Space's tab. A page that is gone says so, without "Try again", and leaves the list.

What others shared with the person is of no Space, so a computer has it in a place under the line of the icon bar, with a line over the list that says so to someone with several Spaces. There the first page opens, and the search looks in what is loaded. A computer's Artifacts has files only. An iPad has no list of a Space's pages, and keeps "Yours" and "Shared with me" as tabs in Artifacts.

A phone, and any window as narrow, has both lists in Pages (`PhonePagesPlace.kt`), under a switch with "This Space" and "Shared with me"; its Artifacts has files only. The pages of the Space are cards like those of Boards, under "Pinned" and "All pages", or with no heading while none is pinned. A row is at least 62 high: a tile of 40, the title, who made it and when, and an arrow. With large text a title takes two lines, and the time goes under a maker it has no room beside. Holding a row opens its menu: Share, Pin and Delete. Over Shared with me the top bar says "All Spaces" with no arrow, and to someone with several Spaces a line says that these pages show in every Space. Those rows have a grey icon, as the server sends no other, the number of open comments, and no menu: sharing, pinning and deleting a page are its owner's. Both lists load more at the end. The server does not search what others shared, so the app reads the rest of it during a search, and says that none match only after that.

A tap opens the page over the whole screen with a back arrow, not the X it has over a chat. Back, or a swipe from the edge, leads to the list where it was. An open page closes as its list is left, and one of another Space goes at once and does not slide. A server that lists no pages but has shared ones has no Pages in the row, and Artifacts then has the iPad's tabs. Turned on its side a phone has an iPad's layout, and turned back it is in Pages again (`PagesWay`).

A bot's computer (`ComputerPane`) opens in the same place on a computer. It has one bar, 44 high: the computer icon, the name, how the bot and the computer stand in `mutedForeground` (in `foreground` when the bot asks for the person), then the control buttons 28 high, screenshot, "...", full window and close. In the full window the 44 of the window's top strip stay empty over the bar, and the panel keeps 8 from the edges, so no button moves between the two. The buttons are always whole: with less room the status is cut, and goes under 64, then the name, which goes under 48. A cut status shows in full when the pointer rests on it. In a bar under 420 the screenshot and the full window move into the "..." menu. How a change went is a line at the panel's bottom, for 4 seconds.

The room beside an open computer is shared in `ComputerRoom.kt`: the computer gets 840 first, what is left widens the chat from 380 to 560, and the rest is the computer's again. It is never under 420 beside the chat; with less room it covers the chat. Take control in a chat opens the full window at once and leaves the chat and the list under it as they were (`BotComputers.beside`).

While a page, a board or a computer stands beside the chat, the chat list stays only where a chat of 560 and a computer of 840 fit beside it, which is a window of 1782 with the list at its usual width. A page goes by the same width, though its chat is 380, so the list does the same for both (`listFitsBesideOpenChat`). Otherwise the list hides until nothing stands there (`SidebarViewModel.besideChat`), without changing the choice that is kept. The sidebar button, its shortcut, search, a new bot and the Bots icon bring it back. That choice holds while one takes the other's place in the same chat, and is forgotten when the side closes or another chat opens. A page in full size, or under a computer that has the whole window, still counts. A page beside its list, one with no chat beside it, a side chat and a helper's work do not.

The list of boards makes room for an open item in the same way (`SidebarViewModel` again, with a key of its own). It stays only where the board keeps 960 beside the list and the item, which is a window of 1646 with both at their usual width (`listFitsBesideBoardItem`). 960 is four Kanban columns of 220, their gaps and the space at the sides (`BoardRoomyWidth`). It is the same for every board and view, so the list does not come and go as they change. A choice made beside an item holds for the other items of that board, and is forgotten when the item closes or another board opens. While no board shows (none is there, they cannot be read, or a new one is being chosen) the list always shows and the window has no sidebar button (`BoardsViewModel.needsList`).

A side chat (`SideChatPane`) takes the page's place at the right, 380 wide, with its name and a close button in a bar as high as the chat's. The profile, a page, a side chat and a helper's work close one another. On a phone it slides over the chat.

A helper's work (`HelperPane`) opens the same way from its card (`HelperCard`): the task as a grey message at the right, the tools as in a reply, and what it says as the bot's message, with Reply, Stop and View files in chat under them. In a side chat it opens under the card.

On a computer the messages, the message box and what stands on it are one column at most 960 wide (`Nadi2Dimens.threadMaxWidth`), and so is a conversation between two bots. A message takes at most 70% of it for the person and 85% for a bot, never more than 624 (`bubbleMaxWidth`). Both limits are the web app's. On touch the column stops at 720.

A question and a permission (`AskCard`, `ChoiceCard`) are read before they are answered, so their title, detail and options are one size in `foreground` (`askTextStyle`): 15/22 on a computer and 16/21 on touch, with the title semibold and the hint under the options at 13/18 or 14/18 in `mutedForeground`. A command stays in monospace. An option's letter stands beside its first line. The other cards keep their short line under the title at `caption`.

A call the person made to a bot is one card on their side (`CallCard`), with its length and, once opened, all that was said. `phoneCalls` puts it together from the messages of the call, which are stored one by one. What is not words, such as a page or a permission, has its own row under the card.

A call that goes on is a bar (`CallBar`) or shown large (`CallLayer`). Both take their word, icon and colour from `CallState.look`, the only place that says how a state looks; add a state there and nowhere else. The bot in it is `CallState.botState`: it listens, speaks, waits, or shows the step it is on while it works out an answer, and rests while there is no connection. `BotStates` has that too, so it looks the same in the chat list. What waits for the person has the word, icon and colour of "Needs you". The bar is 48 high on a computer and 56 on touch, with corners of 22. From 560 wide it is one line with the sound bars and the way to the transcript, and under that two lines. It stands on the message box, and at the end of every page without one (`CallBarUnder`), which then ends over it. Large, the call is a card 360 wide at the top right of a wide window, and the whole screen of a phone. The call button is the send button of an empty message box. It opens the large call on a phone and the bar in a wide window. Escape makes the large call small and does not hang up. The sound bars measure nothing, and stand still with Reduce Motion.

Cards about skills, tool servers and the bot's computer (`WorkCards.kt`) are `CardShell`s whose state and calls live in `ChatCards`, one for each open chat, so scrolling away loses nothing. A card whose route the server lacks keeps the line that says to use the web, as the calls of bots do. A computer card shows a picture of the screen; controlling it opens the bot's chat on the web. Once answered it is one quiet line (`SettledRow`), like an answered permission.

A connected app's own card (`AppCard`) starts as one closed row, 44 high: the app's logo, or its initial on a dark tile, at 24, its name semibold, what it did in `mutedForeground`, and a chevron. It fills the message on touch and is at most 520 wide on a computer. It stands where it came in the message, so over the words when it came before them. It never opens by itself, and until it is opened nothing of the app is read or run. Open, what the app draws stands in an inset under the row, as high as its content from 44 to 320, within which it scrolls. A card that does not load, ends or says nothing for 15 seconds says so there, with Try again. Closing it ends its web view. In what two bots say to each other, and in the panel over other apps, the row does not open; where there is no web view (Windows, Linux and Intel Macs) the line that says to use the web is under it.

A link from a chat goes through `LinkPrompt`: the server's own pages, mail and phone links open at once, a trusted site too, and anything else asks first, with the host in full ink and look-alike letters shown as `xn--` names. The button that trusts the site names it and never cuts the name off. Things in a chat open links with `LocalUriHandler`, so they need nothing of their own.

A link to a page, `[title](page:<id>)`, never goes to `LocalUriHandler` (`PageLinks.kt`). It is the page's icon and its title in the colour of the text around it, over a line of that colour at 10% on a computer and 30% on touch, and it opens the page with `LocalOpenPage`, as a page card does. Where that is null, or the id is not 1 to 64 letters, digits, `_` and `-`, it is only the title. A `Text` that shows a message's words draws them with `pageLinks`, which also gives a screen reader an action for each page. Copying a message keeps the Markdown, as in the web app.

An open picture (`ImageViewer`) closes with Escape, its close button and the system's back. While it is not zoomed, it also closes from the picture's surroundings (`ViewerClosing.kt`). On a computer that is one click on the empty space around the picture, at once; the controls and the gaps between them keep their clicks. On a phone it is a swipe up or down, settled as the finger passes the touch slop: the picture follows, the controls are gone after 240 points and the black after 60% of the height. Letting go 120 points away, or with a flick over 800 points a second, closes; otherwise the picture springs back. With Reduce Motion it is closed or back at once.

A video shows its first picture, its length, name and size, and plays over the window (`VideoStage`). Space plays and pauses, the left and right arrows skip 5 seconds and Escape closes. At full screen the controls go away while it plays. macOS (Apple silicon) and iOS play videos in the app; elsewhere a video is a file card.

## Tables, diagrams and maths

A table and a diagram in a reply have the same bar over them as a code block: what it is at the left, Copy at the right, and for a table Expand. A diagram takes its colours from the tokens, shrinks to fit its bubble down to 80% and then scrolls sideways. A formula in a line sits on the line's baseline; one of its own is centred. All are shown as their source until they are drawn.

## Avatars

A bot is drawn from its stored avatar value (`botLook` in `BotLook.kt`), so the same bot looks the same everywhere. `#RRGGBB` is its colour, with the shape its id picks. `#RRGGBB::shape_N` has a chosen shape: `BotShape` in `ui/bots` lists the numbers. 0 to 7 are the first eight, and ten numbers from 808 to 823 are the newer ones; an app that does not know them draws a number as its remainder by 8, which is why they are not in a row. Any other number is drawn by that same rule. The body has the colour as it is saved. What goes with a bot, such as your bubbles and its name, has the calmer shade. The size, spacing and tilt of its eyes come from its id. A photo is shown as it is. The server's `avatarSet` changes nothing here: there is one drawn style for every bot. A colour from the palette's earlier version shows as today's. The New bot and Edit bot forms change either part and leave the other as it was, to the digit (`lookWithColor`, `lookWithShape`). They set only how a bot looks: photo, name, shape and colour. What it does is on its profile, where the Instructions card opens a page with the instructions, their history and how other bots see it. Leaving that page with changes asks, and a page that goes away by itself keeps them for that bot until they are saved or the app closes (`UnsavedInstructions`). Group avatars stack two or three members, or show `+N`.

The bots are drawn in `ui/bots`, a port of a drawing library under the MIT licence (see `NOTICE`): `BotPainter` paints a frame, `BotPuppet` moves it, and `BotFigure` puts it on the screen. The finish is matte, and the only one: soft light and shade along the edge, with no reflections and no bright line. So `BotTones` limits how pale or dark that edge gets, and on a dark page a dark body such as Ink has a lighter one, or it would be lost there. `BotFigure` tells the drawing which page it is on. A still bot has 14 bands of shade and a moving one 6, or 3 when it is small, stepped so that no band shows as a line; `BotPicturesTest` holds the two together. A bot at work moves, and its face shows what it does (`BotState`). `BotStates` holds that for every bot, from the open chat's steps and the chat list, so each place shows the same; do not work it out in a screen. A cheer, a hop and a slump play only for what happens while the app looks (`BotMood.news`). A photo moves as the body does and has no face. A resting bot holds still, and is drawn once and kept as a picture. On a computer it turns toward the pointer while the pointer is over its row in the chat list, and back when it leaves. Nothing moves under Reduce Motion (`LocalReduceMotion`), while the window is hidden, or off screen; with Reduce Motion the face still changes, without moving, and the green dot and the words beside it ("Working" in the chat list, what the bot is doing in its open chat) always show. All copies of a bot on screen share one motion. It is read only while drawing, so it does not compose the row again.

On a computer, Compose draws the whole window for every frame anything asks for, and a moving dot costs about as much as a whole avatar. So what moves while a bot works shares one 30 frames a second clock (`workingFrames`): the avatars and the spinner of a running step. Use it for anything else that moves for long. Compose's endless animations and Material's spinner ask for every frame of the display, and one of them on screen undoes the limit.

## Dates and times

Never write a date or time pattern. `ChatTimeLabels.format` (`ChatTime.kt`) asks the system through `rememberDateTimeFormat`, so the locale, the date order and the 12 or 24 hour setting are the device's. On a Mac the desktop app reads the 12 or 24 hour choice from the system's settings, because Java does not know it, and the packaged app carries `jdk.localedata` for languages other than English.

## Seeing it

`./gradlew :apps:desktop:renderScreenshots` draws every screen and a sheet of every component at iPhone and Mac size, light and dark; see [development.md](development.md).
