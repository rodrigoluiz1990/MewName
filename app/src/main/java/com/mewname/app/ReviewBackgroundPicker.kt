package com.mewname.app

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mewname.app.domain.BackgroundAcronymStore
import com.mewname.app.domain.SpecialBackgroundCatalog
import com.mewname.app.model.PokemonScreenData
import com.mewname.app.model.SpecialBackgroundType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class BackgroundChoice(val assetPath: String, val name: String, val type: SpecialBackgroundType, val acronym: String?,
    val releaseDate: String? = null)

/** Collection backgrounds with the trainer's acronyms, newest game release first. Null while loading. */
@Composable
internal fun rememberBackgroundChoices(): List<BackgroundChoice>? {
    val context = LocalContext.current
    return produceState<List<BackgroundChoice>?>(null, context) {
        value = withContext(Dispatchers.IO) { loadBackgroundChoices(context) }
    }.value
}

internal fun loadBackgroundChoices(context: Context): List<BackgroundChoice> {
    val acronyms = BackgroundAcronymStore.acronyms(context)
    val dates = backgroundReleaseDates(context)
    return sortBackgroundChoices(SpecialBackgroundCatalog.files(context).filter { it.endsWith(".png", true) }.map { path ->
        val file = path.substringAfterLast('/')
        BackgroundChoice(path, backgroundCollectionDisplayName(file), SpecialBackgroundCatalog.type(path), acronyms[path], dates[file])
    })
}

/** Newest release first; backgrounds without a known date go last, by name. ISO dates sort as text. */
internal fun sortBackgroundChoices(choices: List<BackgroundChoice>): List<BackgroundChoice> =
    choices.sortedWith(compareBy<BackgroundChoice> { it.releaseDate == null }
        .thenByDescending { it.releaseDate }.thenBy { it.name.lowercase() })

/** First release date per collection file name, from the bundled catalog. */
internal fun backgroundReleaseDates(context: Context): Map<String, String> = runCatching {
    val json = org.json.JSONObject(context.assets.open(com.mewname.app.domain.AssetPaths.BACKGROUND_RELEASE_DATES)
        .bufferedReader().use { it.readText() }).getJSONObject("dates")
    json.keys().asSequence().associateWith { json.getString(it) }
}.getOrDefault(emptyMap())

/** Selecting a background also teaches the learned reference of this read which card it is. */
internal fun PokemonScreenData.withBackground(context: Context, choice: BackgroundChoice?, linkReference: String?): PokemonScreenData {
    if (choice == null) return copy(hasSpecialBackground = false, specialBackgroundType = null,
        specialBackgroundFile = null, specialBackgroundAcronym = null)
    BackgroundAcronymStore.link(context, linkReference, choice.assetPath)
    return copy(hasSpecialBackground = true, specialBackgroundType = choice.type,
        specialBackgroundFile = choice.assetPath, specialBackgroundAcronym = choice.acronym)
}

internal fun PokemonScreenData.withBackgroundCategory(type: SpecialBackgroundType?): PokemonScreenData =
    copy(hasSpecialBackground = type != null, specialBackgroundType = type,
        specialBackgroundFile = null, specialBackgroundAcronym = null)

/** The category symbol of the first name preset, which a background without its own acronym uses. */
internal fun defaultBackgroundSymbol(context: Context, type: SpecialBackgroundType): String {
    val raw = context.getSharedPreferences("mewname_prefs", Context.MODE_PRIVATE).getString("saved_presets", null)
    val symbols = raw?.let { runCatching { decodeSavedPresets(it).configs.firstOrNull()?.symbols }.getOrNull() }
        ?: com.mewname.app.model.defaultSymbols()
    return symbols[type.symbolKey]?.takeIf { it.isNotBlank() } ?: symbols["SPECIAL_BACKGROUND"].orEmpty()
}

/** Collection modal: shows the category default and saves only an acronym that differs from it. */
@Composable
internal fun BackgroundAcronymEditor(assetPath: String) {
    val context = LocalContext.current
    val language = appLanguage()
    val default = remember(assetPath) { defaultBackgroundSymbol(context, SpecialBackgroundCatalog.type(assetPath)) }
    var saved by remember(assetPath) { mutableStateOf(BackgroundAcronymStore.acronym(context, assetPath)) }
    var text by remember(assetPath) { mutableStateOf(saved ?: default) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppGlassTextField(text, { text = it.take(BackgroundAcronymStore.MAX_LENGTH) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(lt(language, "Sigla no nome sugerido", "Symbol in suggested names", "Sigla en el nombre sugerido")) },
            supportingText = { Text(lt(language, "Padrão da categoria: $default", "Category default: $default", "Predeterminada de la categoría: $default")) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            AppSecondaryButton(onClick = {
                BackgroundAcronymStore.setAcronym(context, assetPath, null, default)
                saved = null; text = default
            }, enabled = saved != null) { Text(lt(language, "Restaurar padrão", "Restore default", "Restaurar predeterminado")) }
            AppActionButton(onClick = {
                BackgroundAcronymStore.setAcronym(context, assetPath, text, default)
                saved = BackgroundAcronymStore.acronym(context, assetPath)
            }, enabled = text.isNotBlank() && text.trim() != (saved ?: default)) { Text(lt(language, "Salvar", "Save", "Guardar")) }
        }
    }
}

/** List mode: the customized backgrounds below the categories, plus a chip for the full picker. */
@Composable
internal fun SpecialBackgroundCustomRow(draft: PokemonScreenData, choices: List<BackgroundChoice>?,
    onSelect: (BackgroundChoice?) -> Unit, onOpenPicker: () -> Unit) {
    val language = appLanguage()
    val custom = choices.orEmpty().filter { it.acronym != null || it.assetPath == draft.specialBackgroundFile }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        custom.forEach { choice ->
            val selected = draft.hasSpecialBackground && draft.specialBackgroundFile == choice.assetPath
            ToggleChip("${choice.name} ${choice.acronym.orEmpty()}".trim(), selected,
                { onSelect(if (selected) null else choice) }, compact = true)
        }
        ToggleChip(lt(language, "Outros fundos…", "More backgrounds…", "Otros fondos…"), false, onOpenPicker, compact = true)
    }
}

/**
 * Icon mode: only an icon, highlighted while a background is set; tapping opens the picker.
 * The icon is the chosen background's artwork, or the button icon chosen in the layout.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SpecialBackgroundIconField(draft: PokemonScreenData, choices: List<BackgroundChoice>?, onOpenPicker: () -> Unit,
    modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val language = appLanguage()
    val layout = LocalReviewLayout.current
    val current = choices?.firstOrNull { it.assetPath == draft.specialBackgroundFile }
    val label = when {
        !draft.hasSpecialBackground -> lt(language, "Fundo especial: nenhum", "Special background: none", "Fondo especial: ninguno")
        current != null -> listOfNotNull(current.name, current.acronym).joinToString(" ")
        else -> (draft.specialBackgroundType ?: SpecialBackgroundType.SPECIAL).localizedLabel(language)
    }
    Box(modifier.height(GlassFieldHeight).widthIn(min = GlassFieldHeight)
        .clip(RoundedCornerShape(GlassFieldCorner)).background(appControlFill(draft.hasSpecialBackground))
        .combinedClickable(onClick = onOpenPicker, onLongClickLabel = label,
            onLongClick = { android.widget.Toast.makeText(context, label, android.widget.Toast.LENGTH_SHORT).show() })
        .semantics { contentDescription = label }
        .padding(4.dp), contentAlignment = Alignment.Center) {
        val size = layout.iconSize(ReviewSelector.BG_SPECIAL).dp
        if (current != null) BackgroundArtwork(current.assetPath, null, Modifier.size(GlassFieldHeight - 8.dp))
        else FilterTagIcon(layout.backgroundPickerIconPath(), Modifier.size(size), symbolSize = (size.value * .75f).sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SpecialBackgroundPickerModal(draft: PokemonScreenData, choices: List<BackgroundChoice>?,
    onDismiss: () -> Unit, onSelectCategory: (SpecialBackgroundType?) -> Unit, onSelect: (BackgroundChoice) -> Unit,
    /** Category order and visibility arranged in the layout editor. */
    categories: List<SpecialBackgroundType> = SpecialBackgroundType.entries) {
    val language = appLanguage()
    var category by remember { mutableStateOf<SpecialBackgroundType?>(null) }
    var query by remember { mutableStateOf("") }
    val visible = choices.orEmpty().filter {
        (category == null || it.type == category) && normalizeSearch(it.name).contains(normalizeSearch(query))
    }
    ReviewModalCard(Modifier.widthIn(max = 400.dp).fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReviewModalHeader(lt(language, "Fundo especial", "Special background", "Fondo especial"), onDismiss)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ToggleChip(lt(language, "Nenhum", "None", "Ninguno"), !draft.hasSpecialBackground, { onSelectCategory(null) }, compact = true)
                categories.forEach { type ->
                    val categoryOnly = draft.hasSpecialBackground && draft.specialBackgroundFile == null &&
                        (draft.specialBackgroundType ?: SpecialBackgroundType.SPECIAL) == type
                    ToggleChip(type.localizedLabel(language), categoryOnly, { onSelectCategory(type) }, compact = true)
                }
            }
            AppGlassTextField(query, { query = it }, Modifier.fillMaxWidth(), search = true, singleLine = true,
                label = { Text(lt(language, "Buscar fundo", "Search background", "Buscar fondo")) })
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppChoiceChip(category == null, { category = null }, label = { Text(lt(language, "Todos", "All", "Todos")) })
                categories.forEach { type ->
                    AppChoiceChip(category == type, { category = type }, label = { Text(type.localizedLabel(language)) })
                }
            }
            if (choices == null) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyVerticalGrid(GridCells.Adaptive(84.dp), Modifier.fillMaxWidth().heightIn(max = 320.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(visible, key = { it.assetPath }) { choice ->
                    val selected = draft.hasSpecialBackground && draft.specialBackgroundFile == choice.assetPath
                    Surface(Modifier.clickable { onSelect(choice) }, shape = RoundedCornerShape(14.dp),
                        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else glassFieldBorder(false),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0f)) {
                        Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            BackgroundArtwork(choice.assetPath, choice.name, Modifier.size(56.dp))
                            Text(choice.acronym ?: "", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(choice.name, style = MaterialTheme.typography.labelSmall, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
