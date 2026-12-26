package ai.antigem.ui.settings

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.myraa.GlowCapsuleBox
import ai.antigem.myraa.GlowPillButton
import ai.antigem.myraa.GlowProgressBar
import ai.antigem.myraa.rememberGlowPalette
import ai.antigem.ui.components.PetSession
import ai.antigem.ui.components.pet.PetKind
import ai.antigem.ui.components.pet.PetSettings
import ai.antigem.ui.components.pet.pack.PackInfo
import ai.antigem.ui.components.pet.pack.PetPacks
import ai.antigem.ui.components.pet.pack.PetStore
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/*
 * Settings → Pets → Pet Store: pets published on GitHub (the AntiGem Pets repository, plus any repository the user adds
 * by link). Tabs All / Installed / Updates (swipe between them); a pet is downloaded once with Get, then Use; Update
 * appears when the store has a newer zip than the one installed from it.
 */

private const val TAB_ALL = 0
private const val TAB_INSTALLED = 1
private const val TAB_UPDATES = 2

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun PetStoreScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { AuthPreferences(context) }
    val petJson by prefs.petSettingsJson.collectAsState(initial = null)
    val settings = remember(petJson) { petJson?.let { PetSettings.fromJson(it) } }
    val sources by PetStore.sources.collectAsState()
    val catalogs by PetStore.catalogs.collectAsState()
    val busy by PetStore.busy.collectAsState()
    val packs by PetPacks.packs.collectAsState()
    var sourceFilter by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(TAB_ALL) }
    val pager = rememberPagerState(initialPage = tab) { 3 }
    var detail by remember { mutableStateOf<PetStore.Entry?>(null) }
    var adding by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(Unit) {
        PetStore.init(context)
        refreshing = true
        PetStore.refresh()
        refreshing = false
    }
    LaunchedEffect(pager.currentPage) { tab = pager.currentPage }
    LaunchedEffect(tab) { if (pager.currentPage != tab) pager.animateScrollToPage(tab) }

    val shown = sources.filter { sourceFilter.isEmpty() || it.key == sourceFilter }
    val all = PetStore.all(catalogs, shown)
    val installed = all.filter { PetStore.stateOf(it, packs) != PetStore.State.GET }
    val updates = all.filter { PetStore.stateOf(it, packs) == PetStore.State.UPDATE }

    val usePet: (String) -> Unit = { id ->
        scope.launch {
            prefs.updatePetSettingsJson { old -> PetSettings.fromJson(old).withPack(id).toJson() }
            prefs.setGemmyEnabled(true)
            prefs.setHasSeenGemmyIntro(true)
            PetSession.hidden.value = false
        }
    }
    val get: (PetStore.Entry) -> Unit = { e ->
        scope.launch {
            PetStore.install(e)
                .onSuccess { r -> Toast.makeText(context, L.pets.packs.imported(r.info.name), Toast.LENGTH_SHORT).show() }
                .onFailure { x -> Toast.makeText(context, L.pets.store.failed(x.message ?: x.javaClass.simpleName), Toast.LENGTH_LONG).show() }
        }
    }
    val remove: (PetStore.Entry) -> Unit = { e ->
        scope.launch {
            PetPacks.delete(e.id)
            prefs.updatePetSettingsJson { old -> PetSettings.fromJson(old).let { if (it.kind == PetKind.PACK && it.packId == e.id) it.copy(kind = PetKind.GEMMY) else it }.toJson() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        val palette = rememberGlowPalette()
        // ----- sources -----
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (sources.size > 1) {
                GlowPillButton(
                    text = L.pets.store.allSources,
                    selected = sourceFilter.isEmpty(),
                    onClick = { sourceFilter = "" },
                    height = 32.dp
                )
            }
            sources.forEach { s ->
                val shownName = displayCineBrand(s.name)
                if (s.builtIn) {
                    GlowPillButton(
                        text = shownName,
                        selected = sourceFilter == s.key,
                        onClick = { sourceFilter = if (sourceFilter == s.key) "" else s.key },
                        height = 32.dp
                    )
                } else {
                    InputChip(
                        selected = sourceFilter == s.key,
                        onClick = { sourceFilter = if (sourceFilter == s.key) "" else s.key },
                        shape = RoundedCornerShape(50),
                        label = { Text(shownName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            Text("✕", fontSize = 12.sp, modifier = Modifier.clickable {
                                if (sourceFilter == s.key) sourceFilter = ""
                                PetStore.removeSource(s.key)
                            }.padding(2.dp))
                        }
                    )
                }
            }
            GlowPillButton(
                text = L.pets.store.addSource,
                selected = false,
                onClick = { adding = true },
                height = 32.dp
            )
        }

        // ----- tabs (GlowCapsule pill row, swipe pager below) -----
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(50))
                .background(palette.pillBg)
                .border(1.dp, palette.border.copy(alpha = 0.7f), RoundedCornerShape(50))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlowPillButton(
                text = L.pets.store.tabAll,
                selected = pager.currentPage == TAB_ALL,
                onClick = { tab = TAB_ALL },
                height = 34.dp,
                modifier = Modifier.weight(1f)
            )
            GlowPillButton(
                text = L.pets.store.tabInstalled(installed.size),
                selected = pager.currentPage == TAB_INSTALLED,
                onClick = { tab = TAB_INSTALLED },
                height = 34.dp,
                modifier = Modifier.weight(1f)
            )
            GlowPillButton(
                text = L.pets.store.tabUpdates(updates.size),
                selected = pager.currentPage == TAB_UPDATES,
                onClick = { tab = TAB_UPDATES },
                height = 34.dp,
                modifier = Modifier.weight(1f)
            )
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            val list = when (page) {
                TAB_INSTALLED -> installed
                TAB_UPDATES -> updates
                else -> all
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(span = { GridItemSpan(2) }) {
                    StoreStatus(shown, catalogs, refreshing, list.isEmpty(), page) {
                        scope.launch {
                            refreshing = true
                            PetStore.refresh()
                            refreshing = false
                        }
                    }
                }
                items(list, key = { it.key }) { e ->
                    StoreCard(
                        e = e,
                        state = PetStore.stateOf(e, packs),
                        inUse = settings?.kind == PetKind.PACK && settings.packId == e.id,
                        progress = busy[e.key],
                        onOpen = { detail = e },
                        onGet = { get(e) },
                        onUse = { usePet(e.id) }
                    )
                }
            }
        }
    }

    detail?.let { e ->
        StoreDetail(
            e = e,
            state = PetStore.stateOf(e, packs),
            info = packs.firstOrNull { it.id == e.id },
            inUse = settings?.kind == PetKind.PACK && settings.packId == e.id,
            progress = busy[e.key],
            onGet = { get(e) },
            onUse = { usePet(e.id); detail = null },
            onRemove = { remove(e); detail = null },
            onClose = { detail = null }
        )
    }
    if (adding) AddSourceDialog(onDismiss = { adding = false })
}

/** Where the lists come from, how fresh they are, errors, Refresh; and what an empty tab means. */
@Composable
private fun StoreStatus(
    sources: List<PetStore.Source>,
    catalogs: Map<String, PetStore.Catalog>,
    refreshing: Boolean,
    empty: Boolean,
    page: Int,
    onRefresh: () -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(L.pets.store.intro, fontSize = 12.5.sp, lineHeight = 17.sp, color = muted, modifier = Modifier.weight(1f))
            if (refreshing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else TextButton(onClick = onRefresh) { Text(L.pets.store.refresh) }
        }
        RepoCard()
        Spacer(Modifier.height(6.dp))
        sources.forEach { s ->
            catalogs[s.key]?.error?.let { err ->
                Text(L.pets.store.sourceError(displayCineBrand(s.name), err), fontSize = 12.sp, lineHeight = 16.sp, color = ai.antigem.theme.AppColors.warning)
            }
        }
        if (empty && !refreshing) {
            Spacer(Modifier.height(24.dp))
            Text(
                when (page) {
                    TAB_INSTALLED -> L.pets.store.emptyInstalled
                    TAB_UPDATES -> L.pets.store.emptyUpdates
                    else -> L.pets.store.emptyAll
                },
                fontSize = 13.sp, color = muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Where the store's pets live: the CineCode-AI Pets repository on GitHub, how to make and share your own pet there. */
@Composable
private fun RepoCard() {
    val context = LocalContext.current
    val palette = rememberGlowPalette()
    GlowCapsuleBox(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        active = false,
        contentPadding = PaddingValues(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("🐾", fontSize = 22.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(displayCineBrand(L.pets.store.shareTitle), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Text(displayCineBrand(L.pets.store.shareSub), fontSize = 11.5.sp, lineHeight = 15.5.sp, color = palette.muted)
            }
            Spacer(Modifier.width(6.dp))
            GlowPillButton(
                text = L.pets.store.openGithub,
                selected = false,
                height = 32.dp,
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${PetStore.DEFAULT_REPO}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun StorePicture(e: PetStore.Entry, modifier: Modifier) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier.background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.14f), accent.copy(alpha = 0.03f)))),
        contentAlignment = Alignment.Center
    ) {
        if (e.previewUrl.isNotEmpty()) {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(context).data(e.previewUrl).crossfade(true).build(),
                contentDescription = e.name,
                contentScale = ContentScale.Fit,
                filterQuality = if (e.pixelArt) FilterQuality.None else FilterQuality.Low,
                modifier = Modifier.fillMaxSize().padding(8.dp)
            )
        } else {
            Text(e.emoji.ifEmpty { "🐾" }, fontSize = 40.sp)
        }
    }
}

@Composable
private fun StoreCard(
    e: PetStore.Entry,
    state: PetStore.State,
    inUse: Boolean,
    progress: Float?,
    onOpen: () -> Unit,
    onGet: () -> Unit,
    onUse: () -> Unit
) {
    val palette = rememberGlowPalette()
    GlowCapsuleBox(
        cornerRadius = 24.dp,
        active = inUse,
        animateSweep = inUse,
        onClick = onOpen
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StorePicture(e, Modifier.fillMaxWidth().height(114.dp))
            Spacer(Modifier.height(7.dp))
            Text(
                (e.name + " " + e.emoji).trim(),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Text(
                listOfNotNull(e.authors.firstOrNull()?.let(::displayCineBrand), sizeLabel(e.size)).joinToString(" · "),
                fontSize = 11.5.sp,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Spacer(Modifier.height(8.dp))
            StoreButton(state, inUse, progress, onGet, onUse, Modifier.padding(horizontal = 10.dp).fillMaxWidth())
        }
    }
}

/** Get / downloading / Use / In use / Update / Replace (a pet with this id from somewhere else is installed). */
@Composable
private fun StoreButton(state: PetStore.State, inUse: Boolean, progress: Float?, onGet: () -> Unit, onUse: () -> Unit, modifier: Modifier) {
    val palette = rememberGlowPalette()
    when {
        progress != null -> Column(modifier.height(34.dp), verticalArrangement = Arrangement.Center) {
            Text(L.pets.store.downloading((progress * 100).toInt()), fontSize = 11.sp, color = palette.muted)
            Spacer(Modifier.height(4.dp))
            GlowProgressBar(progress = progress, height = 5.dp)
        }
        state == PetStore.State.GET -> GlowPillButton(text = L.pets.store.get, selected = true, onClick = onGet, height = 34.dp, modifier = modifier)
        state == PetStore.State.UPDATE -> GlowPillButton(text = L.pets.store.update, selected = true, onClick = onGet, height = 34.dp, modifier = modifier)
        state == PetStore.State.OTHER -> GlowPillButton(text = L.pets.store.replace, selected = false, onClick = onGet, height = 34.dp, modifier = modifier)
        inUse -> GlowPillButton(text = L.pets.settings.inUse, selected = true, onClick = {}, enabled = true, height = 34.dp, modifier = modifier)
        else -> GlowPillButton(text = L.pets.settings.use, selected = false, onClick = onUse, height = 34.dp, modifier = modifier)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoreDetail(
    e: PetStore.Entry,
    state: PetStore.State,
    info: PackInfo?,
    inUse: Boolean,
    progress: Float?,
    onGet: () -> Unit,
    onUse: () -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text((e.name + " " + e.emoji).trim()) },
        text = {
            Column {
                StorePicture(e, Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(16.dp)))
                Spacer(Modifier.height(10.dp))
                if (e.description.isNotBlank()) Text(e.description, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(8.dp))
                val by = e.authors.joinToString(", ") { displayCineBrand(it) }
                if (by.isNotEmpty()) Text(L.pets.packs.by(by), fontSize = 12.5.sp, color = muted)
                Text(listOfNotNull(L.pets.store.version(e.version), e.license, sizeLabel(e.size)).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.5.sp, color = muted)
                Text(L.pets.store.stats(e.animations, e.frames, e.states.size), fontSize = 12.5.sp, color = muted)
                if (info != null && info.storeVersion.isNotEmpty() && state == PetStore.State.UPDATE) {
                    Text(L.pets.store.installedVersion(info.storeVersion), fontSize = 12.5.sp, color = muted)
                }
                if (e.tags.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        e.tags.forEach { t ->
                            Text("#$t", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                TextButton(
                    onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(e.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                    contentPadding = PaddingValues(0.dp)
                ) { Text(L.pets.store.viewSource(displayCineBrand(e.source.name)), fontSize = 12.5.sp) }
                if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            when {
                progress != null -> {}
                state == PetStore.State.GET -> Button(onClick = onGet) { Text(L.pets.store.get) }
                state == PetStore.State.UPDATE -> Button(onClick = onGet) { Text(L.pets.store.update) }
                state == PetStore.State.OTHER -> Button(onClick = onGet) { Text(L.pets.store.replace) }
                inUse -> TextButton(onClick = onClose) { Text(L.common.close) }
                else -> Button(onClick = onUse) { Text(L.pets.settings.use) }
            }
        },
        dismissButton = {
            Row {
                if (state != PetStore.State.GET && progress == null) TextButton(onClick = onRemove) { Text(L.pets.packs.delete, color = ai.antigem.theme.AppColors.danger) }
                if (!(inUse && state == PetStore.State.INSTALLED)) TextButton(onClick = onClose) { Text(L.common.close) }
            }
        }
    )
}

@Composable
private fun AddSourceDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.pets.store.addTitle) },
        text = {
            Column {
                Text(L.pets.store.addSub, fontSize = 12.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it; error = null },
                    singleLine = true,
                    placeholder = { Text("https://github.com/user/repo") },
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(enabled = link.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    PetStore.addSource(link)
                        .onSuccess { onDismiss() }
                        .onFailure { error = L.pets.store.addFailed(it.message ?: "?") }
                    busy = false
                }
            }) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text(L.pets.store.add)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.common.cancel) } }
    )
}

private fun displayCineBrand(raw: String): String =
    raw.replace(Regex("antigem", RegexOption.IGNORE_CASE), "CineCode-AI")

private fun sizeLabel(bytes: Long): String? = when {
    bytes <= 0 -> null
    bytes < 1024 * 1024 -> "${(bytes + 1023) / 1024} KB"
    else -> "%.1f MB".format(bytes / 1048576.0)
}
