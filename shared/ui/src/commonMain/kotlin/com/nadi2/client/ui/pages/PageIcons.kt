package com.nadi2.client.ui.pages

import androidx.compose.ui.graphics.vector.ImageVector
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.icons.lucide

/** The icons a bot can give a page, by the names the server has for them. Those only pages use are drawn here. */
internal object PageIcons {
    private val drawn = HashMap<String, ImageVector>()

    /** Sparkles for a page without one, as on the web, and for a name this app does not know. */
    fun of(name: String?): ImageVector = when (name) {
        "globe" -> Nadi2Icons.Globe
        "building-2" -> Nadi2Icons.Building2
        "calendar" -> Nadi2Icons.Calendar
        "clock" -> Nadi2Icons.Clock
        "credit-card" -> Nadi2Icons.CreditCard
        "receipt" -> Nadi2Icons.Receipt
        "gift" -> Nadi2Icons.Gift
        "chart-column" -> Nadi2Icons.ChartColumn
        "check" -> Nadi2Icons.Check
        "circle-check" -> Nadi2Icons.CircleCheck
        "x" -> Nadi2Icons.X
        "circle-x" -> Nadi2Icons.CircleX
        "circle-alert" -> Nadi2Icons.CircleAlert
        "triangle-alert" -> Nadi2Icons.TriangleAlert
        "info" -> Nadi2Icons.Info
        "shield-check" -> Nadi2Icons.ShieldCheck
        "lock" -> Nadi2Icons.Lock
        "bell" -> Nadi2Icons.Bell
        "star" -> Nadi2Icons.Star
        "user" -> Nadi2Icons.User
        "users" -> Nadi2Icons.Users
        "mail" -> Nadi2Icons.Mail
        "phone" -> Nadi2Icons.Phone
        "sun" -> Nadi2Icons.Sun
        "moon" -> Nadi2Icons.Moon
        "cloud" -> Nadi2Icons.Cloud
        "laptop" -> Nadi2Icons.Laptop
        "monitor" -> Nadi2Icons.Monitor
        "smartphone" -> Nadi2Icons.Smartphone
        "bot" -> Nadi2Icons.Bot
        "camera" -> Nadi2Icons.Camera
        "file" -> Nadi2Icons.File
        "file-text" -> Nadi2Icons.FileText
        "folder" -> Nadi2Icons.Folder
        "clipboard-list" -> Nadi2Icons.ClipboardList
        "book-open" -> Nadi2Icons.BookOpen
        "image" -> Nadi2Icons.Image
        "link" -> Nadi2Icons.Link
        "external-link" -> Nadi2Icons.ExternalLink
        "download" -> Nadi2Icons.Download
        "truck" -> Nadi2Icons.Truck
        "key" -> Nadi2Icons.Key
        "wrench" -> Nadi2Icons.Wrench
        "settings" -> Nadi2Icons.Settings
        "search" -> Nadi2Icons.Search
        "pencil" -> Nadi2Icons.Pencil
        "trash-2" -> Nadi2Icons.Trash2
        "plus" -> Nadi2Icons.Plus
        "refresh-cw" -> Nadi2Icons.RefreshCw
        "list-checks" -> Nadi2Icons.ListChecks
        "arrow-up-right" -> Nadi2Icons.ArrowUpRight
        "chevron-right" -> Nadi2Icons.ChevronRight
        else -> PATHS[name]?.let { paths -> drawn.getOrPut(name!!) { lucide(name, *paths) } } ?: Nadi2Icons.Sparkles
    }

    private val PATHS: Map<String, Array<String>> = mapOf(
        "plane" to arrayOf(
            "M17.8 19.2 16 11l3.5-3.5C21 6 21.5 4 21 3c-1-.5-3 0-4.5 1.5L13 8 4.8 6.2c-.5-.1-.9.1-1.1.5l-.3.5c-.2.5-.1 1 .3 1.3L9 12l-2 3H4l-1 1 3 2 2 3 1-1v-3l3-2 3.5 5.3c.3.4.8.5 1.3.3l.5-.2c.4-.3.6-.7.5-1.2z",
        ),
        "train-front" to arrayOf(
            "M8 3.1V7a4 4 0 0 0 8 0V3.1",
            "m9 15-1-1",
            "m15 15 1-1",
            "M9 19c-2.8 0-5-2.2-5-5v-4a8 8 0 0 1 16 0v4c0 2.8-2.2 5-5 5Z",
            "m8 19-2 3",
            "m16 19 2 3",
        ),
        "bus" to arrayOf(
            "M8 6v6",
            "M15 6v6",
            "M2 12h19.6",
            "M18 18h3s.5-1.7.8-2.8c.1-.4.2-.8.2-1.2 0-.4-.1-.8-.2-1.2l-1.4-5C20.1 6.8 19.1 6 18 6H4a2 2 0 0 0-2 2v10h3",
            "M5 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M9 18h5",
            "M14 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        ),
        "car" to arrayOf(
            "M19 17h2c.6 0 1-.4 1-1v-3c0-.9-.7-1.7-1.5-1.9C18.7 10.6 16 10 16 10s-1.3-1.4-2.2-2.3c-.5-.4-1.1-.7-1.8-.7H5c-.6 0-1.1.4-1.4.9l-1.4 2.9A3.7 3.7 0 0 0 2 12v4c0 .6.4 1 1 1h2",
            "M5 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M9 17h6",
            "M15 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        ),
        "bike" to arrayOf(
            "M15 17.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0",
            "M2 17.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0",
            "M14 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M12 17.5V14l-3-3 4-3 2 3h2",
        ),
        "ship" to arrayOf(
            "M12 2v2",
            "M12 9.189V13",
            "M19 12V6a2 2 0 00-2-2H7a2 2 0 00-2 2v6",
            "M19.38 19A11.6 11.6 0 0021 13l-8.188-3.639a2 2 0 00-1.624 0L3 13.001a11.6 11.6 0 002.81 7.76",
            "M2 20c.6.5 1.2 1 2.5 1 2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1s1.2 1 2.5 1c2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1",
        ),
        "luggage" to arrayOf(
            "M6 20a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2",
            "M8 18V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v14",
            "M10 20h4",
            "M14 20a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M6 20a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        ),
        "ticket" to arrayOf(
            "M2 9a3 3 0 0 1 0 6v2a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-2a3 3 0 0 1 0-6V7a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2Z",
            "M13 5v2",
            "M13 17v2",
            "M13 11v2",
        ),
        "hotel" to arrayOf(
            "M10 22v-6.57",
            "M12 11h.01",
            "M12 7h.01",
            "M14 15.43V22",
            "M15 16a5 5 0 0 0-6 0",
            "M16 11h.01",
            "M16 7h.01",
            "M8 11h.01",
            "M8 7h.01",
            "M6 2h12a2 2 0 0 1 2 2v16a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-16a2 2 0 0 1 2 -2Z",
        ),
        "bed" to arrayOf(
            "M2 4v16",
            "M2 8h18a2 2 0 0 1 2 2v10",
            "M2 17h20",
            "M6 8v9",
        ),
        "tent" to arrayOf(
            "M3.5 21 14 3",
            "M20.5 21 10 3",
            "M15.5 21 12 15l-3.5 6",
            "M2 21h20",
        ),
        "map" to arrayOf(
            "M14.106 5.553a2 2 0 0 0 1.788 0l3.659-1.83A1 1 0 0 1 21 4.619v12.764a1 1 0 0 1-.553.894l-4.553 2.277a2 2 0 0 1-1.788 0l-4.212-2.106a2 2 0 0 0-1.788 0l-3.659 1.83A1 1 0 0 1 3 19.381V6.618a1 1 0 0 1 .553-.894l4.553-2.277a2 2 0 0 1 1.788 0z",
            "M15 5.764v15",
            "M9 3.236v15",
        ),
        "map-pin" to arrayOf(
            "M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0",
            "M9 10a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        ),
        "route" to arrayOf(
            "M3 19a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M9 19h8.5a3.5 3.5 0 0 0 0-7h-11a3.5 3.5 0 0 1 0-7H15",
            "M15 5a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        ),
        "compass" to arrayOf(
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "m16.24 7.76-1.804 5.411a2 2 0 0 1-1.265 1.265L7.76 16.24l1.804-5.411a2 2 0 0 1 1.265-1.265z",
        ),
        "flag" to arrayOf(
            "M4 22V4a1 1 0 0 1 .4-.8A6 6 0 0 1 8 2c3 0 5 2 7.333 2q2 0 3.067-.8A1 1 0 0 1 20 4v10a1 1 0 0 1-.4.8A6 6 0 0 1 16 16c-3 0-5-2-8-2a6 6 0 0 0-4 1.528",
        ),
        "house" to arrayOf(
            "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8",
            "M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
        ),
        "store" to arrayOf(
            "M15 21v-5a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v5",
            "M17.774 10.31a1.12 1.12 0 0 0-1.549 0 2.5 2.5 0 0 1-3.451 0 1.12 1.12 0 0 0-1.548 0 2.5 2.5 0 0 1-3.452 0 1.12 1.12 0 0 0-1.549 0 2.5 2.5 0 0 1-3.77-3.248l2.889-4.184A2 2 0 0 1 7 2h10a2 2 0 0 1 1.653.873l2.895 4.192a2.5 2.5 0 0 1-3.774 3.244",
            "M4 10.95V19a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8.05",
        ),
        "landmark" to arrayOf(
            "M10 18v-7",
            "M11.119 2.205a2 2 0 0 1 1.762 0l7.84 3.846A.5.5 0 0 1 20.5 7h-17a.5.5 0 0 1-.22-.949z",
            "M14 18v-7",
            "M18 18v-7",
            "M3 22h18",
            "M6 18v-7",
        ),
        "hospital" to arrayOf(
            "M12 7v4",
            "M14 21v-3a2 2 0 0 0-4 0v3",
            "M14 9h-4",
            "M18 11h2a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2h2",
            "M18 21V5a2 2 0 0 0-2-2H8a2 2 0 0 0-2 2v16",
        ),
        "mountain" to arrayOf(
            "m8 3 4 8 5-5 5 15H2L8 3z",
        ),
        "tree-pine" to arrayOf(
            "m17 14 3 3.3a1 1 0 0 1-.7 1.7H4.7a1 1 0 0 1-.7-1.7L7 14h-.3a1 1 0 0 1-.7-1.7L9 9h-.2A1 1 0 0 1 8 7.3L12 3l4 4.3a1 1 0 0 1-.8 1.7H15l3 3.3a1 1 0 0 1-.7 1.7H17Z",
            "M12 22v-3",
        ),
        "calendar-check" to arrayOf(
            "M8 2v3",
            "M16 2v3",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z",
            "M3 9h18",
            "m9 15 2 2 4-4",
        ),
        "timer" to arrayOf(
            "M10 2L14 2",
            "M12 14L15 11",
            "M4 14a8 8 0 1 0 16 0a8 8 0 1 0 -16 0",
        ),
        "hourglass" to arrayOf(
            "M5 22h14",
            "M5 2h14",
            "M17 22v-4.172a2 2 0 0 0-.586-1.414L12 12l-4.414 4.414A2 2 0 0 0 7 17.828V22",
            "M7 2v4.172a2 2 0 0 0 .586 1.414L12 12l4.414-4.414A2 2 0 0 0 17 6.172V2",
        ),
        "wallet" to arrayOf(
            "M19 7V4a1 1 0 0 0-1-1H5a2 2 0 0 0 0 4h15a1 1 0 0 1 1 1v4h-3a2 2 0 0 0 0 4h3a1 1 0 0 0 1-1v-2a1 1 0 0 0-1-1",
            "M3 5v14a2 2 0 0 0 2 2h15a1 1 0 0 0 1-1v-4",
        ),
        "banknote" to arrayOf(
            "M4 6h16a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2Z",
            "M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M6 12h.01M18 12h.01",
        ),
        "coins" to arrayOf(
            "M13.744 17.736a6 6 0 1 1-7.48-7.48",
            "M15 6h1v4",
            "m6.134 14.768.866-.5 2 3.464",
            "M10 8a6 6 0 1 0 12 0a6 6 0 1 0 -12 0",
        ),
        "shopping-cart" to arrayOf(
            "m2.05 2.05 1.099-.028a1 1 0 0 1 1.008.815l2.69 14.347A1 1 0 0 0 7.83 18H18",
            "M4.563 5h16.435a1 1 0 0 1 .981 1.204l-1.026 6.226A2 2 0 0 1 18.962 14H6.25",
            "M16 20a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M6 20a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        ),
        "shopping-bag" to arrayOf(
            "M16 10a4 4 0 0 1-8 0",
            "M3.103 6.034h17.794",
            "M3.4 5.467a2 2 0 0 0-.4 1.2V20a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6.667a2 2 0 0 0-.4-1.2l-2-2.667A2 2 0 0 0 17 2H7a2 2 0 0 0-1.6.8z",
        ),
        "tag" to arrayOf(
            "M12.586 2.586A2 2 0 0 0 11.172 2H4a2 2 0 0 0-2 2v7.172a2 2 0 0 0 .586 1.414l8.704 8.704a2.426 2.426 0 0 0 3.42 0l6.58-6.58a2.426 2.426 0 0 0 0-3.42z",
            "M7 7.5a.5 .5 0 1 0 1 0a.5 .5 0 1 0 -1 0",
        ),
        "percent" to arrayOf(
            "M19 5L5 19",
            "M4 6.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0",
            "M15 17.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0",
        ),
        "chart-line" to arrayOf(
            "M3 3v16a2 2 0 0 0 2 2h16",
            "m19 9-5 5-4-4-3 3",
        ),
        "chart-pie" to arrayOf(
            "M21 12c.552 0 1.005-.449.95-.998a10 10 0 0 0-8.953-8.951c-.55-.055-.998.398-.998.95v8a1 1 0 0 0 1 1z",
            "M21.21 15.89A10 10 0 1 1 8 2.83",
        ),
        "trending-up" to arrayOf(
            "M16 7h6v6",
            "m22 7-8.5 8.5-5-5L2 17",
        ),
        "trending-down" to arrayOf(
            "M16 17h6v-6",
            "m22 17-8.5-8.5-5 5L2 7",
        ),
        "activity" to arrayOf(
            "M22 12h-2.48a2 2 0 0 0-1.93 1.46l-2.35 8.36a.25.25 0 0 1-.48 0L9.24 2.18a.25.25 0 0 0-.48 0l-2.35 8.36A2 2 0 0 1 4.49 12H2",
        ),
        "target" to arrayOf(
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M6 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0",
            "M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        ),
        "database" to arrayOf(
            "M3 5a9 3 0 1 0 18 0a9 3 0 1 0 -18 0",
            "M3 5V19A9 3 0 0 0 21 19V5",
            "M3 12A9 3 0 0 0 21 12",
        ),
        "circle-help" to arrayOf(
            "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
            "M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3",
            "M12 17h.01",
        ),
        "heart" to arrayOf(
            "M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5",
        ),
        "thumbs-up" to arrayOf(
            "M15 5.88 14 10h5.83a2 2 0 0 1 1.92 2.56l-2.33 8A2 2 0 0 1 17.5 22H4a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2h2.76a2 2 0 0 0 1.79-1.11L12 2a3.13 3.13 0 0 1 3 3.88Z",
            "M7 10v12",
        ),
        "zap" to arrayOf(
            "M15.914 4a1.5 1.5 0 00-2.474-1.561l-9 9A1.5 1.5 0 005.5 14h4.002a.5.5 0 01.471.666L8.086 20a1.5 1.5 0 002.475 1.56l9-9A1.5 1.5 0 0018.5 10h-3.997a.5.5 0 01-.472-.667z",
        ),
        "trophy" to arrayOf(
            "M10 14.66V17a1 1 0 0 1-1 1 2 2 0 0 0-2 2v2",
            "M14 14.66V17a1 1 0 0 0 1 1 2 2 0 0 1 2 2v2",
            "M17.916 10H19.5A2.5 2.5 0 0 0 22 7.5V5a1 1 0 0 0-1-1h-3",
            "M4 22h16",
            "M6 9a6 6 0 0 0 12 0V3a1 1 0 0 0-1-1H7a1 1 0 0 0-1 1z",
            "M6.084 10H4.5A2.5 2.5 0 0 1 2 7.5V5a1 1 0 0 1 1-1h3",
        ),
        "user-plus" to arrayOf(
            "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2",
            "M5 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0",
            "M19 8L19 14",
            "M22 11L16 11",
        ),
        "handshake" to arrayOf(
            "m11 17 2 2a1 1 0 1 0 3-3",
            "m14 14 2.5 2.5a1 1 0 1 0 3-3l-3.88-3.88a3 3 0 0 0-4.24 0l-.88.88a1 1 0 1 1-3-3l2.81-2.81a5.79 5.79 0 0 1 7.06-.87l.47.28a2 2 0 0 0 1.42.25L21 4",
            "m21 3 1 11h-2",
            "M3 3 2 14l6.5 6.5a1 1 0 1 0 3-3",
            "M3 4h8",
        ),
        "briefcase" to arrayOf(
            "M16 20V4a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16",
            "M4 6h16a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2Z",
        ),
        "graduation-cap" to arrayOf(
            "M21.42 10.922a1 1 0 0 0-.019-1.838L12.83 5.18a2 2 0 0 0-1.66 0L2.6 9.08a1 1 0 0 0 0 1.832l8.57 3.908a2 2 0 0 0 1.66 0z",
            "M22 10v6",
            "M6 12.5V16a6 3 0 0 0 12 0v-3.5",
        ),
        "stethoscope" to arrayOf(
            "M11 2v2",
            "M5 2v2",
            "M5 3H4a2 2 0 0 0-2 2v4a6 6 0 0 0 12 0V5a2 2 0 0 0-2-2h-1",
            "M8 15a6 6 0 0 0 12 0v-3",
            "M18 10a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        ),
        "message-circle" to arrayOf(
            "M2.992 16.342a2 2 0 0 1 .094 1.167l-1.065 3.29a1 1 0 0 0 1.236 1.168l3.413-.998a2 2 0 0 1 1.099.092 10 10 0 1 0-4.777-4.719",
        ),
        "send" to arrayOf(
            "M14.536 21.686a.5.5 0 0 0 .937-.024l6.5-19a.496.496 0 0 0-.635-.635l-19 6.5a.5.5 0 0 0-.024.937l7.93 3.18a2 2 0 0 1 1.112 1.11z",
            "m21.854 2.147-10.94 10.939",
        ),
        "video" to arrayOf(
            "m16 13 5.223 3.482a.5.5 0 0 0 .777-.416V7.87a.5.5 0 0 0-.752-.432L16 10.5",
            "M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2Z",
        ),
        "share-2" to arrayOf(
            "M15 5a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M3 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M15 19a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M8.59 13.51L15.42 17.49",
            "M15.41 6.51L8.59 10.49",
        ),
        "utensils" to arrayOf(
            "M3 2v7c0 1.1.9 2 2 2h4a2 2 0 0 0 2-2V2",
            "M7 2v20",
            "M21 15V2a5 5 0 0 0-5 5v6c0 1.1.9 2 2 2h3Zm0 0v7",
        ),
        "coffee" to arrayOf(
            "M10 2v2",
            "M14 2v2",
            "M16 8a1 1 0 0 1 1 1v8a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V9a1 1 0 0 1 1-1h14a4 4 0 1 1 0 8h-1",
            "M6 2v2",
        ),
        "wine" to arrayOf(
            "M8 22h8",
            "M7 10h10",
            "M12 15v7",
            "M12 15a5 5 0 0 0 5-5c0-2-.5-4-2-8H9c-1.5 4-2 6-2 8a5 5 0 0 0 5 5Z",
        ),
        "pizza" to arrayOf(
            "m12 14-1 1",
            "m13.75 18.25-1.25 1.42",
            "M17.775 5.654a15.68 15.68 0 0 0-12.121 12.12",
            "M18.8 9.3a1 1 0 0 0 2.1 7.7",
            "M21.964 20.732a1 1 0 0 1-1.232 1.232l-18-5a1 1 0 0 1-.695-1.232A19.68 19.68 0 0 1 15.732 2.037a1 1 0 0 1 1.232.695z",
        ),
        "cake" to arrayOf(
            "M20 21v-8a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8",
            "M4 16s.5-1 2-1 2.5 2 4 2 2.5-2 4-2 2.5 2 4 2 2-1 2-1",
            "M2 21h20",
            "M7 8v3",
            "M12 8v3",
            "M17 8v3",
            "M7 4h.01",
            "M12 4h.01",
            "M17 4h.01",
        ),
        "cooking-pot" to arrayOf(
            "M2 12h20",
            "M20 12v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-8",
            "m4 8 16-4",
            "m8.86 6.78-.45-1.81a2 2 0 0 1 1.45-2.43l1.94-.48a2 2 0 0 1 2.43 1.46l.45 1.8",
        ),
        "salad" to arrayOf(
            "M19.496 12a2.5 2.5 0 00.399-2.214A2 2 0 0020.32 6.5 2 2 0 0019 3a2 2 0 00-1.5.68 2 2 0 00-3.287.424 2.5 2.5 0 00-3.189 2.06A3 3 0 0012 12l4-4",
            "M4 12a1 1 0 00-.99 1.133A9 9 0 0012 21a9 9 0 008.99-7.867A1 1 0 0020 12z",
            "M7 21h10",
            "M9.85 6.907A3.5 3.5 0 005.05 12",
        ),
        "cloud-sun" to arrayOf(
            "M12 2v2",
            "m4.93 4.93 1.41 1.41",
            "M20 12h2",
            "m19.07 4.93-1.41 1.41",
            "M15.947 12.65a4 4 0 0 0-5.925-4.128",
            "M13 22H7a5 5 0 1 1 4.9-6H13a3 3 0 0 1 0 6Z",
        ),
        "cloud-rain" to arrayOf(
            "M4 14.899A7 7 0 1 1 15.71 8h1.79a4.5 4.5 0 0 1 2.5 8.242",
            "M16 14v6",
            "M8 14v6",
            "M12 16v6",
        ),
        "cloud-snow" to arrayOf(
            "M4 14.899A7 7 0 1 1 15.71 8h1.79a4.5 4.5 0 0 1 2.5 8.242",
            "M8 15h.01",
            "M8 19h.01",
            "M12 17h.01",
            "M12 21h.01",
            "M16 15h.01",
            "M16 19h.01",
        ),
        "snowflake" to arrayOf(
            "m10 20-1.25-2.5L6 18",
            "M10 4 8.75 6.5 6 6",
            "m14 20 1.25-2.5L18 18",
            "m14 4 1.25 2.5L18 6",
            "m17 21-3-6h-4",
            "m17 3-3 6 1.5 3",
            "M2 12h6.5L10 9",
            "m20 10-1.5 2 1.5 2",
            "M22 12h-6.5L14 15",
            "m4 10 1.5 2L4 14",
            "m7 21 3-6-1.5-3",
            "m7 3 3 6h4",
        ),
        "wind" to arrayOf(
            "M12.8 19.6A2 2 0 1 0 14 16H2",
            "M17.5 8a2.5 2.5 0 1 1 2 4H2",
            "M9.8 4.4A2 2 0 1 1 11 8H2",
        ),
        "umbrella" to arrayOf(
            "M12 13v7a2 2 0 0 0 4 0",
            "M12 2v2",
            "M20.992 13a1 1 0 0 0 .97-1.274 10.284 10.284 0 0 0-19.923 0A1 1 0 0 0 3 13z",
        ),
        "thermometer" to arrayOf(
            "M14 4v10.54a4 4 0 1 1-4 0V4a2 2 0 0 1 4 0Z",
        ),
        "droplet" to arrayOf(
            "M12 22a7 7 0 0 0 7-7c0-2-1-3.9-3-5.5s-3.5-4-4-6.5c-.5 2.5-2 4.9-4 6.5C6 11.1 5 13 5 15a7 7 0 0 0 7 7z",
        ),
        "leaf" to arrayOf(
            "M11 20a10 10 0 0010-10 25.9 25.9 0 00-1.04-7.281 1 1 0 00-1.755-.325C15.833 5.5 13 5.5 9.8 6.1A7 7 0 0011 20",
            "M2 21a5 5 0 012.911-4.544C7.613 15.212 8.351 15.24 11 13",
        ),
        "server" to arrayOf(
            "M4 2h16a2 2 0 0 1 2 2v4a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-4a2 2 0 0 1 2 -2Z",
            "M4 14h16a2 2 0 0 1 2 2v4a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-4a2 2 0 0 1 2 -2Z",
            "M6 6L6.01 6",
            "M6 18L6.01 18",
        ),
        "wifi" to arrayOf(
            "M12 20h.01",
            "M2 8.82a15 15 0 0 1 20 0",
            "M5 12.859a10 10 0 0 1 14 0",
            "M8.5 16.429a5 5 0 0 1 7 0",
        ),
        "code" to arrayOf(
            "m16 18 6-6-6-6",
            "m8 6-6 6 6 6",
        ),
        "newspaper" to arrayOf(
            "M15 18h-5",
            "M18 14h-8",
            "M4 22h16a2 2 0 0 0 2-2V4a2 2 0 0 0-2-2H8a2 2 0 0 0-2 2v16a2 2 0 0 1-4 0v-9a2 2 0 0 1 2-2h2",
            "M11 6h6a1 1 0 0 1 1 1v2a1 1 0 0 1 -1 1h-6a1 1 0 0 1 -1 -1v-2a1 1 0 0 1 1 -1Z",
        ),
        "package" to arrayOf(
            "M11 21.73a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73z",
            "M12 22V12",
            "M3.29 7 12 12 20.71 7",
            "m7.5 4.27 9 5.15",
        ),
        "lightbulb" to arrayOf(
            "M15 14c.2-1 .7-1.7 1.5-2.5 1-.9 1.5-2.2 1.5-3.5A6 6 0 0 0 6 8c0 1 .2 2.2 1.5 3.5.7.7 1.3 1.5 1.5 2.5",
            "M9 18h6",
            "M10 22h4",
        ),
        "rocket" to arrayOf(
            "M12 15v5s3.03-.55 4-2c1.08-1.62 0-5 0-5",
            "M4.5 16.5c-1.5 1.26-2 5-2 5s3.74-.5 5-2c.71-.84.7-2.13-.09-2.91a2.18 2.18 0 0 0-2.91-.09",
            "M9 12a22 22 0 0 1 2-3.95A12.88 12.88 0 0 1 22 2c0 2.72-.78 7.5-6 11a22.4 22.4 0 0 1-4 2z",
            "M9 12H4s.55-3.03 2-4c1.62-1.08 5 .05 5 .05",
        ),
        "pill" to arrayOf(
            "m10.5 20.5 10-10a4.95 4.95 0 1 0-7-7l-10 10a4.95 4.95 0 1 0 7 7Z",
            "m8.5 8.5 7 7",
        ),
        "heart-pulse" to arrayOf(
            "M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5",
            "M3.22 13H9.5l.5-1 2 4.5 2-7 1.5 3.5h5.27",
        ),
        "dumbbell" to arrayOf(
            "M17.596 12.768a2 2 0 1 0 2.829-2.829l-1.768-1.767a2 2 0 0 0 2.828-2.829l-2.828-2.828a2 2 0 0 0-2.829 2.828l-1.767-1.768a2 2 0 1 0-2.829 2.829z",
            "m2.5 21.5 1.4-1.4",
            "m20.1 3.9 1.4-1.4",
            "M5.343 21.485a2 2 0 1 0 2.829-2.828l1.767 1.768a2 2 0 1 0 2.829-2.829l-6.364-6.364a2 2 0 1 0-2.829 2.829l1.768 1.767a2 2 0 0 0-2.828 2.829z",
            "m9.6 14.4 4.8-4.8",
        ),
        "music" to arrayOf(
            "M21 16V3a1 1 0 0 0-1.28-.96l-10 2.917a1 1 0 0 0-.72.96V19",
            "M15 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M3 19a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        ),
        "film" to arrayOf(
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z",
            "M7 3v18",
            "M3 7.5h4",
            "M3 12h18",
            "M3 16.5h4",
            "M17 3v18",
            "M17 7.5h4",
            "M17 16.5h4",
        ),
        "arrow-right" to arrayOf(
            "M5 12h14",
            "m12 5 7 7-7 7",
        ),
        "arrow-left" to arrayOf(
            "m12 19-7-7 7-7",
            "M19 12H5",
        ),
    )
}
