package app.phazr.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.phazr.*
import app.phazr.data.*

/** Signing in to Spotify and YouTube Music, and choosing which lists come along. */
@Composable fun AccountsView() = Rows(contentPadding = pads()) { item { PageTop("Accounts", sub = "Bring your playlists into Phazr") }; item { AccountCards() } }

@Composable fun AccountCards() { val app = LocalApp.current; val p = paint; val st by app.accounts.state.collectAsState()
    Column(Modifier.widthIn(max = 720.dp + side() * 2).fillMaxWidth().padding(horizontal = side(), vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        st.work?.let { w -> Column(Modifier.fillMaxWidth().raisedCard(RoundedCornerShape(24.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T(w.name, Type.item, lines = 2)
            if (w.of > 0) Filling(w.done / w.of.toFloat(), "${w.done} of ${w.of}", Modifier.fillMaxWidth()) else T(if (w.done > 0) "${w.done} songs so far" else "Reading the playlist", Type.small, color = p.soft)
            Pill("Stop", Icons.Rounded.Close) { app.accounts.stop() } } }
        T("Signing in is optional. Phazr plays, searches and downloads without an account, and public playlists can be imported with their link.", Type.small, Modifier.padding(horizontal = 6.dp), p.soft, 6)
        st.told?.let { T(it, Type.small, Modifier.padding(horizontal = 6.dp), p.accent, 4) }
        ServiceCard(MusicAccount.YouTube, st); ServiceCard(MusicAccount.Spotify, st)
        val data by app.library.data.collectAsState(); val s = data.settings
        Grouped(radius = 24.dp) { Toggle("Keep imported playlists up to date", "Looks once a day for songs that were added. Songs you removed here stay away.", s.autoSync) { app.library.settings { it.copy(autoSync = !it.autoSync) } } }
        T("Songs play from YouTube Music, also those from Spotify lists. Sign-ins are encrypted on this device and are not part of a backup.", Type.small, Modifier.padding(horizontal = 6.dp), p.soft, 6)
    } }

@Composable private fun ServiceCard(s: MusicAccount, st: Accounts.State) { val app = LocalApp.current; val p = paint; val a = app.accounts; val signed = s in st.signed; val lists = st.lists[s]; val busy = s in st.busy; val sh = RoundedCornerShape(26.dp)
    var chosen by remember(s) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(signed) { if (signed && lists == null && !busy && st.wrong[s] == null) a.refresh(s) }
    Column(Modifier.fillMaxWidth().clip(sh).background(p.panel).border(1.dp, p.line, sh).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Lens(if (s == MusicAccount.Spotify) Icons.Rounded.GraphicEq else Icons.Rounded.LibraryMusic, 42.dp); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) { T(s.label, Type.head); T(if (signed) "Signed in" else "Not signed in", Type.small, color = if (signed) p.accent else p.soft) }
            if (signed) { RoundB(Icons.Rounded.Refresh, "Load the lists again", 44.dp, 21.dp) { a.refresh(s) }; Pill("Sign out") { a.signOut(s); chosen = emptySet() } } }
        st.wrong[s]?.let { T(it, Type.small, color = p.accent, lines = 6) }
        LinkIn(s)
        if (!signed) { if (s == MusicAccount.YouTube) { if (app.platform.signsIn) { T("Google's own sign-in opens in a window. If it refuses a passkey, choose Try another way.", Type.small, color = p.soft, lines = 4); Pill("Sign in with Google", Icons.Rounded.Person, true, true) { app.platform.signInYouTube() } } else T("Signing in is offered in the Android app.", Type.small, color = p.soft, lines = 2) } else SpotifySteps(busy) }
        else if (busy && lists == null) Busy()
        else if (lists != null) { val work = st.work != null
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(if (chosen.isEmpty()) "Import" else "Import ${chosen.size}", Icons.Rounded.Download, chosen.isNotEmpty() && !work) { if (work) app.say("An import is running") else if (chosen.isEmpty()) app.say("Choose a playlist first") else { a.bring(lists.filter { it.id in chosen }); chosen = emptySet() } }
                Pill(if (chosen.size == lists.size) "Choose none" else "Choose all") { chosen = if (chosen.size == lists.size) emptySet() else lists.mapTo(HashSet()) { it.id } } }
            val here = app.library.data.collectAsState().value.playlists.mapTo(HashSet()) { it.id }
            Column { lists.forEach { r -> key(r.id) { val on = r.id in chosen
                Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(16.dp), sink = 0.985f, role = androidx.compose.ui.semantics.Role.Checkbox, label = r.name) { chosen = if (on) chosen - r.id else chosen + r.id }.semantics { selected = on }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Art(r.art, Modifier.size(48.dp), RoundedCornerShape(10.dp), 180, Icons.AutoMirrored.Rounded.QueueMusic); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { T(r.name, Type.item); T(listOfNotNull(r.about.ifBlank { null }, if ("from:${r.key}" in here) "In your library" else null).joinToString(" • "), Type.small, color = p.soft) }; Spacer(Modifier.width(10.dp))
                    Box(Modifier.size(24.dp).clip(CircleShape).background(if (on) p.accent else Color.Transparent).border(1.5.dp, if (on) p.accent else p.faint, CircleShape), contentAlignment = Alignment.Center) { if (on) Ic(Icons.Rounded.Check, 16.dp, p.onAccent) } } } } }
            T("Importing a list again adds its new songs and removes nothing.", Type.small, color = p.soft, lines = 3)
            if (s == MusicAccount.YouTube) { val menu = LocalMenu.current; val d = app.library.data.collectAsState().value; val on = d.settings.likeSync; Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(16.dp), sink = 0.985f, role = androidx.compose.ui.semantics.Role.Switch, label = "Sync likes") { a.likeSync(!on) }.semantics { selected = on }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T("Sync likes", Type.item); T("Likes and unlikes from now on also change your YouTube Music account, and new likes there come here once a day.", Type.small, color = p.soft, lines = 5) }; Spacer(Modifier.width(14.dp)); Switch(on) }
                if (on && d.liked.isNotEmpty()) Pill("Send the likes I already have", Icons.Rounded.Favorite) { menu(Menu.Ask("Send your likes?", "Up to ${d.liked.size} songs will be added to Liked songs in your YouTube Music account. This can take a few minutes.", "Send") { a.sendLikes() }) } } }
    } }

/** The short way: a public playlist comes along with its link alone. */
@Composable private fun LinkIn(s: MusicAccount) { val spot = s == MusicAccount.Spotify; val app = LocalApp.current; val p = paint; var text by remember { mutableStateOf("") }; var wrong by remember { mutableStateOf(false) }
    fun go() { val l = if (spot) Import.spotifyLink(text) else Import.youtubeLink(text); if (l == null) wrong = true else { text = ""; app.nav.go(Page.ImportPage(l)) } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { T("Import with a link", Type.item); T(if (spot) "Works with public playlists and albums, without signing in. In Spotify, choose Share, then Copy link." else "Works with public and unlisted playlists from YouTube and YouTube Music, without signing in. Choose Share there, then Copy link.", Type.small, color = p.soft, lines = 4)
        Field(text, if (spot) "Paste a Spotify link" else "Paste a YouTube link", Modifier.fillMaxWidth(), Icons.Rounded.Link, action = androidx.compose.ui.text.input.ImeAction.Done, onDone = ::go) { text = it; wrong = false }
        if (wrong) T(if (text.isBlank()) "Paste a link first" else if (spot) "That isn't a link to a Spotify playlist or album" else "That isn't a link to a YouTube playlist that others can open", Type.small, color = p.accent, lines = 2)
        Pill("Import playlist", Icons.Rounded.Download, true, true) { go() }
        Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(1.dp).background(p.line)) } }

@Composable private fun SpotifySteps(busy: Boolean) { val app = LocalApp.current; val p = paint; var id by remember { mutableStateOf(app.accounts.clientId) }; var open by remember { mutableStateOf(id.isNotEmpty()) }
    if (!open && !busy) { T("Private playlists and liked songs need a sign-in, and a Spotify account with Premium.", Type.small, color = p.soft, lines = 3); Pill("Sign in with Spotify", Icons.Rounded.Person) { open = true }; return }
    T("For private playlists and liked songs, Spotify wants a personal app to have its own key, and only accepts one from an account with Premium. You make it once:", Type.small, color = p.soft, lines = 4)
    @Composable fun step(n: Int, text: String) = Row { T("$n", Type.item, Modifier.width(24.dp), p.accent); T(text, Type.small, Modifier.weight(1f), lines = 6) }
    step(1, "Open the Spotify dashboard, sign in and choose Create app. Name it as you like and tick Web API.")
    step(2, "Under Redirect URIs add exactly ${Accounts.REDIRECT} and save.")
    step(3, "Copy the app's Client ID and paste it here. The client secret is not needed.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Dashboard", Icons.AutoMirrored.Rounded.OpenInNew) { app.platform.open(Accounts.DASHBOARD) }; Pill("Copy redirect", Icons.Rounded.Link) { app.platform.copy(Accounts.REDIRECT); app.say("Copied") } }
    Field(id, "Client ID", Modifier.fillMaxWidth(), Icons.Rounded.Edit, action = androidx.compose.ui.text.input.ImeAction.Done) { id = it.trim() }
    if (busy) Busy() else Pill("Sign in with Spotify", Icons.Rounded.Person, true, true) { app.accounts.spotify(id) } }
