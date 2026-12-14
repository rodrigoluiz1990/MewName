package com.mewname.app

import androidx.compose.ui.layout.onSizeChanged
import android.content.Intent
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale

import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp

import com.mewname.app.domain.AppLanguage
import com.mewname.app.domain.AssetPaths
import com.mewname.app.domain.MasterIvBadgeCatalog
import com.mewname.app.domain.LoadState
import com.mewname.app.domain.NameGenerator
import com.mewname.app.domain.PokemonFamilySuggester
import com.mewname.app.domain.PokemonMove
import com.mewname.app.domain.PokemonMoveRepository
import com.mewname.app.domain.PokemonMoveSet
import com.mewname.app.domain.PvpRankCalculator
import com.mewname.app.domain.UniquePokemonCatalog
import com.mewname.app.model.EvolutionFlag
import com.mewname.app.model.Gender
import com.mewname.app.model.AdventureEffectDebugInfo
import com.mewname.app.model.AttributeDebugInfo
import com.mewname.app.model.BackgroundDebugInfo
import com.mewname.app.model.CandyDebugInfo
import com.mewname.app.model.EvolutionIconDebugInfo
import com.mewname.app.model.GenderDebugInfo
import com.mewname.app.model.IvDebugInfo
import com.mewname.app.model.LegacyDebugInfo
import com.mewname.app.model.LevelDebugInfo
import com.mewname.app.model.MasterIvBadgeDebugInfo
import com.mewname.app.model.NamingConfig
import com.mewname.app.model.NamingField
import com.mewname.app.model.NormalizedDebugRect
import com.mewname.app.model.PokemonScreenData
import com.mewname.app.model.PokemonSize
import com.mewname.app.model.PvpLeague
import com.mewname.app.model.PvpLeagueRankInfo
import com.mewname.app.model.PvpSpeciesRankInfo
import com.mewname.app.model.SpecialBackgroundType
import com.mewname.app.model.VivillonPattern
import com.mewname.app.model.effectiveBlocks
import com.mewname.app.model.hasVisibleSizeSymbol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

private enum class ReviewTab {
    BASIC,
    PVP,
    EXTRAS
}

internal enum class ReviewIvMode {
    NORMAL,
    SHADOW,
    PURIFIED
}


internal data class ReviewPokemonMoveOption(
    val value: String,
    val label: String,
    val type: String? = null,
    val pvpPower: Int? = null,
    val pvpEnergyDelta: Int? = null
)
internal data class ReviewOptionPicker(
    val title: String,
    val options: List<String>,
    val selectedValue: String?,
    val message: String? = null,
    val verticalOptions: Boolean = false,
    val centeredContent: Boolean = false,
    val anchorBottom: Boolean = false,
    val latestState: (() -> ReviewOptionPicker)? = null,
    val moveOptions: List<ReviewPokemonMoveOption> = emptyList(),
    val onOptionSelected: (String) -> Unit
)

internal fun ReviewOptionPicker.current(): ReviewOptionPicker = latestState?.invoke() ?: this

internal fun liveReviewOptionPicker(state: androidx.compose.runtime.State<ReviewOptionPicker>): ReviewOptionPicker =
    state.value.copy(latestState = { state.value })
internal val LocalReviewOptionPicker = staticCompositionLocalOf<((ReviewOptionPicker) -> Unit)?> { null }

@Volatile
internal var reviewEvolutionStageOrderCache: Map<String, Int>? = null


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewEditorCard(
    initialData: PokemonScreenData,
    fields: List<NamingField>,
    configs: List<NamingConfig> = listOf(NamingConfig()),
    bitmap: Bitmap? = null,
    onConfirm: (PokemonScreenData) -> Unit,
    onExportLog: ((ReviewLogRequest, PokemonScreenData) -> Unit)? = null,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    useLogSelectionModal: Boolean = false,
    glassStyle: Boolean = false,
    /** A suggested name was copied, with the reviewed data it was generated from. */
    onNameCopied: ((PokemonScreenData, String) -> Unit)? = null
) {
    val context = LocalContext.current
    val language = appLanguage()
    val reviewLayout = rememberReviewLayout()
    val logsEnabled = logOptionsEnabled()
    val generator = remember { NameGenerator() }
    var pvpOptions by remember(initialData) {
        mutableStateOf(com.mewname.app.domain.PvpCalculationSettings.read(context))
    }
    val pvpRankCalculator = remember { PvpRankCalculator() }
    val masterIvBadgeCatalog = remember { MasterIvBadgeCatalog() }
    var manualPvpSelection by remember(initialData) { mutableStateOf(false) }
    var draft by remember(initialData, fields) {
        mutableStateOf(
            initialData.copy(
                pokemonName = (initialData.pokemonName ?: initialData.candyFamilyName)?.let { com.mewname.app.domain.pokemonDisplayName(it) }
            ).recalculateIvPercent()
        )
    }
    var baseAttackIv by remember(initialData) { mutableStateOf(initialData.attIv) }
    var baseDefenseIv by remember(initialData) { mutableStateOf(initialData.defIv) }
    var baseStaminaIv by remember(initialData) { mutableStateOf(initialData.staIv) }
    var ivMode by remember(initialData) {
        mutableStateOf(
            when {
                initialData.isPurified -> ReviewIvMode.PURIFIED
                initialData.isShadow -> ReviewIvMode.SHADOW
                else -> ReviewIvMode.NORMAL
            }
        )
    }
    var pokemonExpanded by remember { mutableStateOf(false) }
    var activeIvPicker by remember { mutableStateOf<String?>(null) }
    var showLevelPicker by remember { mutableStateOf(false) }
    var powerUpCaptureLevel by remember(initialData, draft.pokemonName) { mutableStateOf<Int?>(null) }
    var showIvHelp by remember { mutableStateOf(false) }
    var showPokemonHelp by remember { mutableStateOf(false) }
    var showAdventureHelp by remember { mutableStateOf(false) }
    var showLegacyHelp by remember { mutableStateOf(false) }
    var showBackgroundHelp by remember { mutableStateOf(false) }
    var showBackgroundPicker by remember { mutableStateOf(false) }
    val backgroundChoices = rememberBackgroundChoices()
    // Only a reference this read actually matched as special can be taught which card it is.
    val backgroundLinkReference = remember(initialData) {
        initialData.backgroundDebugInfo?.specialReferenceName?.takeIf { initialData.hasSpecialBackground }
    }
    var showSizeHelp by remember { mutableStateOf(false) }
    var showPvpHelp by remember { mutableStateOf(false) }
    var showVivillonHelp by remember { mutableStateOf(false) }
    var showEvolutionHelp by remember { mutableStateOf(false) }
    var showAttributeHelp by remember { mutableStateOf(false) }
    var showLogSelection by remember { mutableStateOf(false) }
    var includeLogOcr by remember { mutableStateOf(false) }
    var includeLogNames by remember { mutableStateOf(false) }
    var selectedDebugFields by remember { mutableStateOf<Set<NamingField>>(emptySet()) }
    val familySuggester = remember { PokemonFamilySuggester() }
    val visibleSizeOptions = remember(configs, draft.size) {
        listOf(PokemonSize.XXS, PokemonSize.XS, PokemonSize.XL, PokemonSize.XXL)
            .filter { configs.hasVisibleSizeSymbol(it) || it == draft.size }
            .ifEmpty { listOf(PokemonSize.XXS, PokemonSize.XS, PokemonSize.XL, PokemonSize.XXL) }
    }
    // Extras are always reviewable; presets only decide whether they are emitted in a name.
    val extrasFields = remember(fields) {
        fields.toSet() + setOf(
            NamingField.SPECIAL_BACKGROUND,
            NamingField.ADVENTURE_EFFECT,
            NamingField.LEGACY_MOVE,
            NamingField.EVOLUTION_TYPE
        )
    }
    val pokemonSuggestions = remember(draft.candyFamilyName, draft.pokemonName) {
        familySuggester.suggestionsFor(context, draft.candyFamilyName, draft.pokemonName)
    }
    val uniqueFormOptions = remember(draft.pokemonName) { UniquePokemonCatalog.optionsFor(draft.pokemonName) }
    val pvpFamilyCandidates = remember(draft.candyFamilyName, draft.pokemonName) {
        familySuggester.familyMembersFor(context, draft.candyFamilyName, draft.pokemonName)
            .ifEmpty {
                listOfNotNull(draft.pokemonName, draft.candyFamilyName)
            }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }
    var manualMasterSelection by remember(draft.pokemonName, ivMode, baseAttackIv, baseDefenseIv, baseStaminaIv) {
        mutableStateOf(false)
    }
    var masterData by remember(draft.pokemonName, ivMode, baseAttackIv, baseDefenseIv, baseStaminaIv) {
        mutableStateOf(draft.copy(masterIvBadgeMatch = null, masterIvBadgeDebugInfo = null))
    }
    LaunchedEffect(draft.pokemonName, ivMode, baseAttackIv, baseDefenseIv, baseStaminaIv, pvpFamilyCandidates) {
        val input = draft.withReviewIvValues(ivMode, baseAttackIv, baseDefenseIv, baseStaminaIv, initialData.isPurified)
        masterData = kotlinx.coroutines.runInterruptible(Dispatchers.Default) {
            buildMasterIvReviewData(context.applicationContext, input, pvpFamilyCandidates, masterIvBadgeCatalog)
        }
    }
    var derivedData by remember(
        draft.pokemonName,
        draft.candyFamilyName,
        draft.level,
        draft.cp,
        ivMode,
        pvpFamilyCandidates,
        baseAttackIv,
        baseDefenseIv,
        baseStaminaIv
    ) {
        mutableStateOf(draft.withReviewIvValues(ivMode, baseAttackIv, baseDefenseIv, baseStaminaIv, initialData.isPurified))
    }
    var derivedLoading by remember { mutableStateOf(false) }
    LaunchedEffect(
        pvpOptions,
        draft.pokemonName,
        draft.candyFamilyName,
        draft.level,
        draft.cp,
        ivMode,
        pvpFamilyCandidates,
        baseAttackIv,
        baseDefenseIv,
        baseStaminaIv
    ) {
        val displayData = draft.withReviewIvValues(ivMode, baseAttackIv, baseDefenseIv, baseStaminaIv, initialData.isPurified)
        val rankingInput = displayData.copy(
            pvpLeague = if (manualPvpSelection) displayData.pvpLeague else null,
            pvpPokemonName = if (manualPvpSelection) displayData.pvpPokemonName else null,
            pvpRank = null
        ).recalculateIvPercent()
        derivedData = displayData
        derivedLoading = false
        if (baseAttackIv != null && baseDefenseIv != null && baseStaminaIv != null && pvpFamilyCandidates.isNotEmpty()) {
            derivedLoading = true
            try {
                val rankingResult = kotlinx.coroutines.runInterruptible(Dispatchers.Default) {
                    buildDerivedReviewData(
                        context = context.applicationContext,
                        data = rankingInput,
                        familyMembers = pvpFamilyCandidates,
                        rankCalculator = pvpRankCalculator,
                        pvpOptions = pvpOptions,
                        masterIvBadgeCatalog = masterIvBadgeCatalog
                    )
                }
                val hasRecalculatedRanks = rankingResult.familyPvpRanks.isNotEmpty()
                derivedData = displayData.copy(
                    familyPvpRanks = rankingResult.familyPvpRanks.ifEmpty { displayData.familyPvpRanks },
                    pvpLeagueRanks = rankingResult.pvpLeagueRanks.ifEmpty { displayData.pvpLeagueRanks },
                    pvpLeague = if (hasRecalculatedRanks) rankingResult.pvpLeague else displayData.pvpLeague,
                    pvpRank = if (hasRecalculatedRanks) rankingResult.pvpRank else displayData.pvpRank,
                    pvpPokemonName = if (hasRecalculatedRanks) rankingResult.pvpPokemonName else displayData.pvpPokemonName,
                    masterIvBadgeMatch = rankingResult.masterIvBadgeMatch ?: displayData.masterIvBadgeMatch,
                    masterIvBadgeDebugInfo = rankingResult.masterIvBadgeDebugInfo ?: displayData.masterIvBadgeDebugInfo
                )
            } finally {
                derivedLoading = false
            }
        }
    }
    // Move and presentation changes stay responsive while rankings keep their last valid result.
    val displayedData = draft.withReviewIvValues(ivMode, baseAttackIv, baseDefenseIv, baseStaminaIv, initialData.isPurified)
    val manualRank = if (manualPvpSelection) derivedData.familyPvpRanks.firstOrNull {
        it.rank != null && it.league == draft.pvpLeague &&
            pvpRankCalculator.canonicalName(context, it.pokemonName) ==
            draft.pvpPokemonName?.let { name -> pvpRankCalculator.canonicalName(context, name) }
    } else null
    val reviewData = displayedData.copy(
        familyPvpRanks = derivedData.familyPvpRanks.ifEmpty { displayedData.familyPvpRanks },
        pvpLeagueRanks = derivedData.pvpLeagueRanks.ifEmpty { displayedData.pvpLeagueRanks },
        pvpLeague = if (derivedData.familyPvpRanks.isEmpty()) displayedData.pvpLeague else manualRank?.league ?: derivedData.pvpLeague,
        pvpRank = if (derivedData.familyPvpRanks.isEmpty()) displayedData.pvpRank else manualRank?.rank ?: derivedData.pvpRank,
        pvpPokemonName = if (derivedData.familyPvpRanks.isEmpty()) displayedData.pvpPokemonName else manualRank?.pokemonName ?: derivedData.pvpPokemonName,
        masterIvBadgeMatch = if (manualMasterSelection) draft.masterIvBadgeMatch else masterData.masterIvBadgeMatch,
        masterIvBadgeDebugInfo = if (manualMasterSelection) null else masterData.masterIvBadgeDebugInfo
    )
    fun sameRankSpecies(left: String?, right: String?): Boolean = left != null && right != null &&
        pvpRankCalculator.canonicalName(context, left) == pvpRankCalculator.canonicalName(context, right)
    val pvpRankSpecies = remember(reviewData.familyPvpRanks, reviewData.pvpLeagueRanks) {
        reviewRankSpecies(context, reviewData, pvpRankCalculator)
    }
    val selectedPvpSpecies = reviewMoveSpecies(draft)
    var moveSetState by remember(selectedPvpSpecies, language) {
        mutableStateOf<LoadState<PokemonMoveSet>>(LoadState.Loading)
    }
    val moveSet = (moveSetState as? LoadState.Success)?.value
        ?: PokemonMoveSet(emptyList(), emptyList())
    val moveStatusMessage = PokemonMoveLoadFeedback.message(
        state = moveSetState,
        pokemonName = selectedPvpSpecies,
        language = language
    )
    LaunchedEffect(context, selectedPvpSpecies, language) {
        moveSetState = LoadState.Loading
        val pokemonName = selectedPvpSpecies?.trim().orEmpty()
        if (pokemonName.isBlank()) {
            moveSetState = LoadState.Empty
        } else {
            try {
                val loadedMoves = withContext(Dispatchers.IO) {
                    PokemonMoveRepository.load(context, pokemonName, language)
                }
                if (loadedMoves.fastMoves.isEmpty() && loadedMoves.chargedMoves.isEmpty()) {
                    moveSetState = LoadState.Empty
                } else {
                    moveSetState = LoadState.Success(loadedMoves)
                    // Options are usable before optional statistics finish loading.
                    try {
                        val enriched = withContext(Dispatchers.IO) {
                            PokemonMoveRepository.enrich(context, loadedMoves, language)
                        }
                        moveSetState = LoadState.Success(enriched)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        PokemonMoveLoadFeedback.reportFailure(pokemonName, exception)
                    }

                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                PokemonMoveLoadFeedback.reportFailure(pokemonName, exception)
                moveSetState = LoadState.Error(exception)
            }
        }
    }
    val movesetRating by produceState<com.mewname.app.domain.MovesetRating?>(null,
        selectedPvpSpecies, moveSet, draft.selectedFastMove, draft.selectedChargedMove) {
        value = null
        value = withContext(Dispatchers.IO) {
            com.mewname.app.domain.MovesetRater.load(context.applicationContext, selectedPvpSpecies,
                moveSet, draft.selectedFastMove, draft.selectedChargedMove)
        }
    }
    val previewUsesLegacyMove = remember(configs) {
        configs.any { config ->
            config.effectiveBlocks().any { block ->
                block.field == NamingField.LEGACY_MOVE || block.field == NamingField.LEGACY_MOVE_NAME
            }
        }
    }
    val legacyMoveSymbol = remember(configs) { legacyMoveSymbol(configs) }
    LaunchedEffect(selectedPvpSpecies, moveSetState) {
        if (moveSetState !is LoadState.Success && moveSetState !is LoadState.Empty) return@LaunchedEffect
        val nextFastMove = draft.selectedFastMove?.takeIf { selected ->
            moveSet.fastMoves.any { it.name == selected }
        }
        val nextChargedMove = draft.selectedChargedMove?.takeIf { selected ->
            moveSet.chargedMoves.any { it.name == selected }
        }
        if (nextFastMove != draft.selectedFastMove || nextChargedMove != draft.selectedChargedMove) {
            draft = draft.copy(
                selectedFastMove = nextFastMove,
                selectedChargedMove = nextChargedMove
            )
        }
    }
    fun selectPvpLeague(league: PvpLeague?) {
        manualPvpSelection = true
        val selectedSpeciesRank = league?.let { selected ->
            reviewData.familyPvpRanks
                .filter { it.league == selected && it.eligible && it.rank != null }
                .minWithOrNull(com.mewname.app.domain.pvpRankComparator(reviewData.pokemonName, { it.rank }, { it.pokemonName }))
        }
        val selectedLeagueRank = if (selectedSpeciesRank == null && league != null) {
            reviewData.pvpLeagueRanks.firstOrNull { it.league == league && it.eligible }
        } else {
            null
        }
        draft = draft.copy(
            pvpLeague = league,
            pvpRank = selectedSpeciesRank?.rank ?: selectedLeagueRank?.rank,
            pvpPokemonName = selectedSpeciesRank?.pokemonName ?: selectedLeagueRank?.pokemonName
        )
    }
    val bestMasterLabel = lt(language, "Melhor combinacao", "Best combination", "Mejor combinacion")
    val otherMasterLabel = lt(language, "Outra combinacao", "Other combination", "Otra combinacion")
    val unknownLabel = lt(language, "Nao identificado", "Not identified", "No identificado")
    val generatedSuggestions = remember(reviewData, configs) {
        val reviewedDraft = reviewData.recalculateIvPercent().normalizeReviewData()
        configs.mapNotNull { config ->
            generator.generate(reviewedDraft, config)
                .trim()
                .takeIf { it.isNotEmpty() }
                ?.let { config.name to it }
        }
    }
    val hasPvpTab = listOf(NamingField.PVP_LEAGUE, NamingField.PVP_RANK).any { it in fields }
    val hasIvModeField = listOf(NamingField.MASTER_IV_BADGE, NamingField.SHADOW, NamingField.PURIFIED, NamingField.PURIFY_MARKER).any { it in fields }
    val hasExtrasTab = listOf(
        NamingField.TYPE,
        NamingField.FAVORITE,
        NamingField.LUCKY,
        NamingField.SIZE,
        NamingField.SPECIAL_BACKGROUND,
        NamingField.ADVENTURE_EFFECT,
        NamingField.LEGACY_MOVE,
        NamingField.LEGACY_MOVE_NAME,
        NamingField.EVOLUTION_TYPE
    ).any { it in fields }
    val reviewTabs = remember(fields, hasPvpTab, hasExtrasTab) {
        buildList {
            add(ReviewTab.BASIC)
            if (hasPvpTab) add(ReviewTab.PVP)
            if (hasExtrasTab) add(ReviewTab.EXTRAS)
        }
    }
    var selectedReviewTab by remember(fields) { mutableStateOf(ReviewTab.BASIC) }
    var activeOptionPicker by remember(language) { mutableStateOf<ReviewOptionPicker?>(null) }
    val activeReviewTab = selectedReviewTab.takeIf { it in reviewTabs } ?: ReviewTab.BASIC
    val screenTabs = reviewLayout.tabs ?: defaultReviewScreenTabs
    var selectedScreenTab by remember { mutableStateOf(screenTabs.first().id) }
    val activeScreenTab = screenTabs.firstOrNull { it.id == selectedScreenTab } ?: screenTabs.first()
    val selectedReviewTabIndex = reviewTabs.indexOf(activeReviewTab).coerceAtLeast(0)
    LaunchedEffect(ivMode, baseAttackIv, baseDefenseIv, baseStaminaIv) {
        val effectiveAttack = effectiveIvForMode(baseAttackIv, ivMode, initialData.isPurified)
        val effectiveDefense = effectiveIvForMode(baseDefenseIv, ivMode, initialData.isPurified)
        val effectiveStamina = effectiveIvForMode(baseStaminaIv, ivMode, initialData.isPurified)
        if (draft.attIv != effectiveAttack || draft.defIv != effectiveDefense || draft.staIv != effectiveStamina) {
            draft = draft.copy(
                attIv = effectiveAttack,
                defIv = effectiveDefense,
                staIv = effectiveStamina
            ).recalculateIvPercent()
        }
    }
    val maxCardHeight = (LocalConfiguration.current.screenHeightDp.dp - 32.dp).coerceAtLeast(360.dp)
    val confirmReviewedData = { copiedName: String ->
        val reviewed = reviewData.recalculateIvPercent().normalizeReviewData()
        onNameCopied?.invoke(reviewed, copiedName)
        onConfirm(reviewed)
    }

    Box(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalReviewLayout provides reviewLayout,
            LocalReviewSelectorCustomization provides true,
            LocalReviewOptionPicker provides { activeOptionPicker = it },
            LocalHideReviewLogMarkers provides (useLogSelectionModal || !logsEnabled),
            LocalGlassReviewStyle provides glassStyle,
            LocalGlassCapture provides bitmap,
            LocalFieldLogMarker provides { label ->
                val field = NamingField.entries.firstOrNull { it.localizedLabel(language) == label }
                    ?: when (label) {
                        "Atk", "Def", "HP" -> null
                        "Ataque cargado", "Ataque carregado", "Charged move" -> NamingField.LEGACY_MOVE_NAME
                        else -> null
                    }
                if (field != null) UnownHeaderIcon(
                    selected = field in selectedDebugFields,
                    onClick = { selectedDebugFields = selectedDebugFields.toggleField(field) },
                    contentDescription = "Log: $label"
                )
            }
        ) {
        Card(
            modifier = Modifier
                .widthIn(max = ReviewScreenMaxWidth)
                .fillMaxWidth()
                .heightIn(max = maxCardHeight)
                .align(Alignment.BottomCenter),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
            border = if (glassStyle) androidx.compose.foundation.BorderStroke(0.75.dp, LocalAppAppearance.current.border) else null,
            colors = CardDefaults.cardColors(containerColor = if (glassStyle) Color.Transparent else MaterialTheme.colorScheme.surface.copy(alpha = 0.68f))
        ) {
            GlassReviewBackdrop(bitmap, glassStyle) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)
            ) {
                SuggestedNamesBlock(
                    suggestions = generatedSuggestions,
                    language = language,
                    onSuggestionSelected = { name -> confirmReviewedData(name) },
                    onCancel = onCancel,
                    onExportLog = onExportLog?.let { export -> {
                        if (useLogSelectionModal) {
                            activeOptionPicker = null
                            activeIvPicker = null
                            showLogSelection = true
                        } else export(ReviewLogRequest(selectedDebugFields), reviewData)
                    } },
                    modifier = Modifier.fillMaxWidth()
                )
                PersonalCollectionReview(data = draft)
                if (reviewLayout.tabs != null) {
                    Box(Modifier.padding(horizontal = ReviewScreenContentPadding)) {
                        ReviewScreenTabs(screenTabs.map { it.label(language) }, screenTabs.indexOf(activeScreenTab), { selectedScreenTab = screenTabs[it].id })
                    }
                } else if (glassStyle) {
                    GlassTabs(
                        labels = reviewTabs.map { tab -> when (tab) {
                            ReviewTab.BASIC -> lt(language, "Geral", "General", "General")
                            ReviewTab.PVP -> "PVP"
                            ReviewTab.EXTRAS -> "Extras"
                        } },
                        selected = selectedReviewTabIndex,
                        onSelected = { selectedReviewTab = reviewTabs[it] }
                    )
                } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    tonalElevation = 1.dp
                ) {
                    ScrollableTabRow(
                        selectedTabIndex = selectedReviewTabIndex,
                        edgePadding = 0.dp,
                        divider = {}
                    ) {
                        reviewTabs.forEach { tab ->
                            Tab(
                                selected = activeReviewTab == tab,
                                onClick = { selectedReviewTab = tab },
                                text = {
                                    Text(
                                        text = when (tab) {
                                            ReviewTab.BASIC -> lt(language, "Geral", "General", "General")
                                            ReviewTab.PVP -> "PVP"
                                            ReviewTab.EXTRAS -> lt(language, "Extras", "Extras", "Extras")
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
                }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = ReviewScreenContentPadding, end = ReviewScreenContentPadding, top = if (glassStyle) 0.dp else 9.dp, bottom = if (glassStyle) 4.5.dp else 9.dp),
                verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)
            ) {
                        if (reviewLayout.tabs != null) {
                val isVivillonForm = isVivillonReviewFamily(draft.pokemonName)
                val isUnownForm = draft.pokemonName.equals("Unown", ignoreCase = true)
                val customKeys = activeScreenTab.fields.filter(reviewLayout::fieldVisible).filter { key -> when (key) {
                    "UNIQUE_FORM" -> !isVivillonForm && !isUnownForm && uniqueFormOptions.isNotEmpty()
                    "UNOWN_LETTER" -> isUnownForm
                    "VIVILLON_PATTERN" -> isVivillonForm
                    "pvp", "pvp_moves" -> true
                    else -> true
                } }
                if (customKeys.isEmpty()) Text(lt(language, "Nenhum campo disponível nesta aba.", "No fields available in this tab.", "No hay campos disponibles en esta pestaña."))
                ReviewTabGrid(activeScreenTab, customKeys) { key ->
                    when (key) {
                        "POKEMON_NAME" -> {
PokemonSuggestionField(
                            label = NamingField.POKEMON_NAME.localizedLabel(language),
                            value = draft.pokemonName.orEmpty(),
                            suggestions = pokemonSuggestions,
                            expanded = pokemonExpanded,
                            onExpandedChange = { pokemonExpanded = it },
                            onValueChange = { draft = draft.copy(pokemonName = it.ifBlank { null }) },
                            useOptionModal = glassStyle,
                            modifier = Modifier.weight(2f)
                        )
                        }
                        "gender" -> {
Column(
                        modifier = Modifier.weight(if (glassStyle) 1.4f else 1f),
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        FieldLabelRow(label = NamingField.GENDER.localizedLabel(language), trailing = {
                            UnownHeaderIcon(
                                selected = NamingField.GENDER in selectedDebugFields,
                                onClick = { selectedDebugFields = selectedDebugFields.toggleField(NamingField.GENDER); showPokemonHelp = !showPokemonHelp },
                                contentDescription = "Log de genero"
                            )
                        })
                        WeightedToggleRow(
                            items = listOf(
                                WeightedToggleItem(
                                    label = "♂",
                                    selected = draft.gender == Gender.MALE,
                                    onClick = {
                                        draft = draft.withSelectedGender(
                                            if (draft.gender == Gender.MALE) Gender.GENDERLESS else Gender.MALE
                                        )
                                    }
                                ),
                                WeightedToggleItem(
                                    label = "♀",
                                    selected = draft.gender == Gender.FEMALE,
                                    onClick = {
                                        draft = draft.withSelectedGender(
                                            if (draft.gender == Gender.FEMALE) Gender.GENDERLESS else Gender.FEMALE
                                        )
                                    }
                                )
                            )
                        )
                    }
                        }
                        "LEVEL" -> {
CompactField(
                        label = NamingField.LEVEL.localizedLabel(language),
                        value = draft.level?.formatLevelDebug().orEmpty(),
                        onValueChange = { draft = draft.copy(level = it.replace(",", ".").toDoubleOrNull()) },
                        readOnly = true,
                        onClick = { showLevelPicker = true },
                        headerTrailing = {
                            UnownHeaderIcon(
                                selected = NamingField.LEVEL in selectedDebugFields,
                                onClick = {
                                    selectedDebugFields = selectedDebugFields.toggleField(NamingField.LEVEL)
                                    showPokemonHelp = !showPokemonHelp
                                },
                                contentDescription = "Log do Pokémon"
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                        }
                        "CP" -> {
CompactField(
                                label = NamingField.CP.localizedLabel(language),
                                value = draft.cp?.toString().orEmpty(),
                                onValueChange = { draft = draft.copy(cp = it.toIntOrNull()) },
                                modifier = Modifier.weight(0.9f)
                            )
                        }
                        "UNIQUE_FORM" -> {
if (isVivillonForm || uniqueFormOptions.isNotEmpty()) {
                    GlassFieldRow {
                        SelectionDropdownField(
                            label = NamingField.UNIQUE_FORM.localizedLabel(language),
                            value = if (isVivillonForm) draft.vivillonPattern?.label ?: unknownLabel
                                else draft.uniqueForm ?: "-",
                            options = if (isVivillonForm) {
                                listOf(unknownLabel) + VivillonPattern.entries.map { it.label }
                            } else {
                                listOf("-") + uniqueFormOptions.map { it.label }
                            },
                            onSelected = { value ->
                                val selected = value.takeUnless { it == "-" }
                                draft = when {
                                    isVivillonForm -> draft.copy(
                                        vivillonPattern = VivillonPattern.entries.firstOrNull { it.label == value }
                                    )
                                    draft.pokemonName.equals("Unown", ignoreCase = true) -> draft.copy(
                                        uniqueForm = selected,
                                        unownLetter = selected
                                    )
                                    else -> draft.copy(uniqueForm = selected)
                                }
                            },
                            headerTrailing = if (isVivillonForm) {
                                {
                                    UnownHeaderIcon(
                                        selected = NamingField.VIVILLON_PATTERN in selectedDebugFields,
                                        onClick = {
                                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.VIVILLON_PATTERN)
                                            showVivillonHelp = !showVivillonHelp
                                        },
                                        contentDescription = "Log da forma única"
                                    )
                                }
                            } else null,
                            useOptionModal = glassStyle,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (isVivillonForm && logsEnabled && showVivillonHelp) {
                        VivillonHelpPanel(pattern = draft.vivillonPattern, info = draft.vivillonDebugInfo, bitmap = bitmap)
                    }
                }
                        }
                        "UNOWN_LETTER" -> {
if (isVivillonForm || uniqueFormOptions.isNotEmpty()) {
                    GlassFieldRow {
                        SelectionDropdownField(
                            label = NamingField.UNOWN_LETTER.localizedLabel(language),
                            value = if (isVivillonForm) draft.vivillonPattern?.label ?: unknownLabel
                                else draft.uniqueForm ?: "-",
                            options = if (isVivillonForm) {
                                listOf(unknownLabel) + VivillonPattern.entries.map { it.label }
                            } else {
                                listOf("-") + uniqueFormOptions.map { it.label }
                            },
                            onSelected = { value ->
                                val selected = value.takeUnless { it == "-" }
                                draft = when {
                                    isVivillonForm -> draft.copy(
                                        vivillonPattern = VivillonPattern.entries.firstOrNull { it.label == value }
                                    )
                                    draft.pokemonName.equals("Unown", ignoreCase = true) -> draft.copy(
                                        uniqueForm = selected,
                                        unownLetter = selected
                                    )
                                    else -> draft.copy(uniqueForm = selected)
                                }
                            },
                            headerTrailing = if (isVivillonForm) {
                                {
                                    UnownHeaderIcon(
                                        selected = NamingField.VIVILLON_PATTERN in selectedDebugFields,
                                        onClick = {
                                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.VIVILLON_PATTERN)
                                            showVivillonHelp = !showVivillonHelp
                                        },
                                        contentDescription = "Log da forma única"
                                    )
                                }
                            } else null,
                            useOptionModal = glassStyle,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (isVivillonForm && logsEnabled && showVivillonHelp) {
                        VivillonHelpPanel(pattern = draft.vivillonPattern, info = draft.vivillonDebugInfo, bitmap = bitmap)
                    }
                }
                        }
                        "VIVILLON_PATTERN" -> {
if (isVivillonForm || uniqueFormOptions.isNotEmpty()) {
                    GlassFieldRow {
                        SelectionDropdownField(
                            label = NamingField.VIVILLON_PATTERN.localizedLabel(language),
                            value = if (isVivillonForm) draft.vivillonPattern?.label ?: unknownLabel
                                else draft.uniqueForm ?: "-",
                            options = if (isVivillonForm) {
                                listOf(unknownLabel) + VivillonPattern.entries.map { it.label }
                            } else {
                                listOf("-") + uniqueFormOptions.map { it.label }
                            },
                            onSelected = { value ->
                                val selected = value.takeUnless { it == "-" }
                                draft = when {
                                    isVivillonForm -> draft.copy(
                                        vivillonPattern = VivillonPattern.entries.firstOrNull { it.label == value }
                                    )
                                    draft.pokemonName.equals("Unown", ignoreCase = true) -> draft.copy(
                                        uniqueForm = selected,
                                        unownLetter = selected
                                    )
                                    else -> draft.copy(uniqueForm = selected)
                                }
                            },
                            headerTrailing = if (isVivillonForm) {
                                {
                                    UnownHeaderIcon(
                                        selected = NamingField.VIVILLON_PATTERN in selectedDebugFields,
                                        onClick = {
                                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.VIVILLON_PATTERN)
                                            showVivillonHelp = !showVivillonHelp
                                        },
                                        contentDescription = "Log da forma única"
                                    )
                                }
                            } else null,
                            useOptionModal = glassStyle,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (isVivillonForm && logsEnabled && showVivillonHelp) {
                        VivillonHelpPanel(pattern = draft.vivillonPattern, info = draft.vivillonDebugInfo, bitmap = bitmap)
                    }
                }
                        }
                        "IV_PERCENT" -> {
CompactField(
                                label = "IV %",
                                value = draft.ivPercent?.toString().orEmpty(),
                                onValueChange = { draft = draft.copy(ivPercent = it.toIntOrNull()?.coerceIn(0, 100)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        "IV_ATTACK" -> {
IvValueButton(
                            label = lt(language, "Atq", "Atk", "Atq"),
                            value = draft.attIv,
                            selected = activeIvPicker == "atk",
                            onClick = { activeIvPicker = if (activeIvPicker == "atk") null else "atk" },
                            modifier = Modifier.weight(1f)
                        )
                        }
                        "IV_DEFENSE" -> {
IvValueButton(
                            label = "Def",
                            value = draft.defIv,
                            selected = activeIvPicker == "def",
                            onClick = { activeIvPicker = if (activeIvPicker == "def") null else "def" },
                            modifier = Modifier.weight(1f)
                        )
                        }
                        "IV_STAMINA" -> {
IvValueButton(
                            label = "HP",
                            value = draft.staIv,
                            selected = activeIvPicker == "hp",
                            onClick = { activeIvPicker = if (activeIvPicker == "hp") null else "hp" },
                            headerTrailing = {
                                UnownHeaderIcon(
                                    selected = NamingField.IV_COMBINATION in selectedDebugFields,
                                    onClick = {
                                        selectedDebugFields = selectedDebugFields.toggleField(NamingField.IV_COMBINATION)
                                        showIvHelp = !showIvHelp
                                    },
                                    contentDescription = "Log de IV"
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        }
                        "MASTER_IV_BADGE" -> {

                    val masterIvCombinations = remember(pvpFamilyCandidates, draft.pokemonName) {
                        masterIvBadgeCatalog.bestCombinations(context.applicationContext, pvpFamilyCandidates, draft.pokemonName)
                    }
                    val masterFamilyName = remember(pvpFamilyCandidates, draft.pokemonName) {
                        masterIvBadgeCatalog.combinationFamilyName(pvpFamilyCandidates, draft.pokemonName)
                    }
                    val masterIvList = listOf(98, 96, 93, 91).joinToString("\n") { percent ->
                        val combination = masterIvCombinations[percent]
                        if (combination == null) {
                            "$percent%: -"
                        } else {
                            "$percent%: ${combination.first}/${combination.second}/${combination.third}"
                        }
                    }
                    SelectionDropdownField(
                        label = "IV Master",
                        value = when (reviewData.masterIvBadgeMatch) {
                            true -> bestMasterLabel
                            false -> otherMasterLabel
                            null -> "-"
                        },
                        options = listOf("-", bestMasterLabel, otherMasterLabel),
                        onSelected = { value ->
                            manualMasterSelection = true
                            draft = draft.copy(
                                masterIvBadgeMatch = when (value) {
                                    bestMasterLabel -> true
                                    otherMasterLabel -> false
                                    else -> null
                                }
                            )
                        },
                        headerTrailing = {
                            UnownHeaderIcon(
                                selected = NamingField.MASTER_IV_BADGE in selectedDebugFields,
                                onClick = {
                                    selectedDebugFields = selectedDebugFields.toggleField(NamingField.MASTER_IV_BADGE)
                                },
                                contentDescription = "Selecionar log de IV Master"
                            )
                        },
                        modalMessage = lt(
                            language,
                            "Melhores combinações da família $masterFamilyName:\n$masterIvList",
                            "Best combinations for the $masterFamilyName family:\n$masterIvList",
                            "Mejores combinaciones de la familia $masterFamilyName:\n$masterIvList"
                        ),
                        verticalOptions = true,
                        centeredContent = true,
                        anchorBottom = true,
                        useOptionModal = true,
                        modifier = Modifier.weight(1f)
                    )

                        }
                        "form" -> {
                            GlassSection(Modifier.weight(1f)) {
                                FieldLabelRow(reviewScreenLabel("form", language))
                                ReviewSelectorGrid(listOf(ReviewIvMode.SHADOW, ReviewIvMode.PURIFIED).map { mode ->
                                    WeightedToggleItem(mode.localizedLabel(language), ivMode == mode) {
                                        val nextMode = if (ivMode == mode) ReviewIvMode.NORMAL else mode
                                        if (ivMode != nextMode) derivedLoading = true
                                        ivMode = nextMode
                                        draft = draft.copy(isShadow = nextMode == ReviewIvMode.SHADOW, isPurified = nextMode == ReviewIvMode.PURIFIED)
                                    }
                                }, listOf(ReviewSelector.SHADOW, ReviewSelector.PURIFIED))
                            }
                        }
                        "EVOLVE" -> {
ReviewSelectorButton(ReviewSelector.EVOLVE, NamingField.EVOLVE_MARKER.localizedLabel(language), draft.shouldEvolve,
                            { draft = draft.copy(shouldEvolve = it) }, Modifier.weight(1f))
                        }
                        "PURIFY" -> {
ReviewSelectorButton(ReviewSelector.PURIFY, NamingField.PURIFY_MARKER.localizedLabel(language), draft.shouldPurify,
                            { draft = draft.copy(shouldPurify = it) }, Modifier.weight(1f))
                        }
                        "ADVENTURE" -> {
ReviewSelectorButton(ReviewSelector.ADVENTURE, NamingField.ADVENTURE_EFFECT.localizedLabel(language),
                                draft.hasAdventureEffect, { draft = draft.copy(hasAdventureEffect = it) }, Modifier.weight(1f))
                        }
                        "LEGACY" -> {
ReviewSelectorButton(ReviewSelector.LEGACY, NamingField.LEGACY_MOVE.localizedLabel(language),
                                draft.hasLegacyMove, { draft = draft.copy(hasLegacyMove = it) }, Modifier.weight(1f))
                        }
                        "TYPE" -> {
CompactField(
                                label = NamingField.TYPE.localizedLabel(language),
                                value = draft.displayTypes(),
                                onValueChange = { value ->
                                    val parsed = parseTypesForReview(value)
                                    draft = draft.copy(
                                        type1 = parsed.firstOrNull(),
                                        type2 = parsed.getOrNull(1)
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        "FAVORITE" -> {
ToggleChip(
                                label = NamingField.FAVORITE.localizedLabel(language),
                                selected = draft.isFavorite,
                                onClick = { draft = draft.copy(isFavorite = !draft.isFavorite) },
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        "LUCKY" -> {
ToggleChip(
                                label = NamingField.LUCKY.localizedLabel(language),
                                selected = draft.isLucky,
                                onClick = { draft = draft.copy(isLucky = !draft.isLucky) },
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        "size" -> {
GlassSection {
                    FieldHeaderRow(
                        label = NamingField.SIZE.localizedLabel(language),
                        selected = NamingField.SIZE in selectedDebugFields,
                        onMarkerClick = {
                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.SIZE)
                            showSizeHelp = !showSizeHelp
                        }
                    )
                    WeightedToggleRow(
                        items = visibleSizeOptions.map { size ->
                            val label = when (size) {
                                PokemonSize.XXS -> "XXS"
                                PokemonSize.XS -> "XS"
                                PokemonSize.XL -> "XL"
                                PokemonSize.XXL -> "XXL"
                                PokemonSize.NORMAL -> "Normal"
                            }
                            WeightedToggleItem(label, draft.size == size) {
                                draft = draft.copy(size = if (draft.size == size) PokemonSize.NORMAL else size)
                            }
                        }
                    )
                    if (logsEnabled && (showSizeHelp)) {
                        SizeHelpPanel(size = draft.size, info = draft.sizeDebugInfo)
                    }
                    }
                        }
                        "background" -> if (reviewLayout.backgroundPicker) {
                            SpecialBackgroundIconField(draft, backgroundChoices, { showBackgroundPicker = true })
                        } else {
GlassSection {
                        FieldHeaderRow(
                            label = NamingField.SPECIAL_BACKGROUND.localizedLabel(language),
                            selected = NamingField.SPECIAL_BACKGROUND in selectedDebugFields,
                            onMarkerClick = {
                                selectedDebugFields = selectedDebugFields.toggleField(NamingField.SPECIAL_BACKGROUND)
                                showBackgroundHelp = !showBackgroundHelp
                            }
                        )
                        val backgroundOptions = reviewLayout.ordered(SpecialBackgroundType.entries.map { ReviewSelector.valueOf("BG_${it.name}") }).map { SpecialBackgroundType.valueOf(it.name.removePrefix("BG_")) }
                            WeightedToggleRow(
                                items = backgroundOptions.map { type ->
                                    val selected = draft.hasSpecialBackground &&
                                        (draft.specialBackgroundType ?: SpecialBackgroundType.SPECIAL) == type
                                    WeightedToggleItem(
                                        label = type.localizedLabel(language),
                                        selected = selected,
                                        onClick = { draft = draft.withBackgroundCategory(if (selected) null else type) }
                                    )
                                }
                            )
                            SpecialBackgroundCustomRow(draft, backgroundChoices,
                                onSelect = { draft = draft.withBackground(context, it, backgroundLinkReference) },
                                onOpenPicker = { showBackgroundPicker = true })
                        if (logsEnabled && showBackgroundHelp) {
                            BackgroundHelpPanel(info = draft.backgroundDebugInfo)
                        }
                    }
                        }
                        "evolution" -> {
GlassSection {
                    FieldHeaderRow(
                        label = NamingField.EVOLUTION_TYPE.localizedLabel(language),
                        selected = NamingField.EVOLUTION_TYPE in selectedDebugFields,
                        onMarkerClick = {
                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.EVOLUTION_TYPE)
                            showEvolutionHelp = !showEvolutionHelp
                        }
                    )
                    WeightedToggleRow(
                        items = listOf(
                            WeightedToggleItem("Baby", EvolutionFlag.BABY in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggleEvolutionStage(EvolutionFlag.BABY))
                            },
                            WeightedToggleItem(lt(language, "Estagio 1", "Stage 1", "Etapa 1"), EvolutionFlag.STAGE1 in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggleEvolutionStage(EvolutionFlag.STAGE1))
                            },
                            WeightedToggleItem(lt(language, "Estagio 2", "Stage 2", "Etapa 2"), EvolutionFlag.STAGE2 in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggleEvolutionStage(EvolutionFlag.STAGE2))
                            },
                            WeightedToggleItem("Mega", EvolutionFlag.MEGA in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.MEGA))
                            },
                            WeightedToggleItem("Dynamax", EvolutionFlag.DYNAMAX in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.DYNAMAX))
                            },
                            WeightedToggleItem("Gigantamax", EvolutionFlag.GIGANTAMAX in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.GIGANTAMAX))
                            },
                            WeightedToggleItem("Terastal", EvolutionFlag.TERASTRAL in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.TERASTRAL))
                            }
                        )
                    )
                    }
                        }
                        "LEGACY_MOVE_NAME" -> {
CompactField(
                            label = NamingField.LEGACY_MOVE_NAME.localizedLabel(language),
                            value = draft.legacyDebugInfo?.matchedLegacyMove.orEmpty(),
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        }
                        "POKEDEX_NUMBER" -> {
CompactField(NamingField.POKEDEX_NUMBER.localizedLabel(language), reviewData.pokedexNumber?.toString().orEmpty(), {}, readOnly = true, modifier = Modifier.fillMaxWidth())
                        }
                        "pvp" -> {
Column(Modifier.fillMaxWidth()) {
PvpQuickControls(ivMode = ivMode, options = pvpOptions,
                    onModeChange = { selected ->
                        derivedLoading = true
                        ivMode = selected
                        draft = draft.applyIvMode(selected)
                    },
                    onOptionsChange = { selected ->
                        if (selected != pvpOptions) {
                            derivedLoading = true
                            pvpOptions = selected
                        }
                    })
GlassSection(verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)) {
                        if (derivedLoading) {
                            Text(
                                lt(language, "Recalculando rankings...", "Recalculating rankings...", "Recalculando rankings..."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (pvpRankSpecies.isEmpty()) {
                            if (NamingField.PVP_RANK in fields) {
                                CompactField(
                                    label = "",
                                    value = reviewData.pvpRank?.toString().orEmpty(),
                                    onValueChange = { draft = draft.copy(pvpRank = it.toIntOrNull()) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            val leagueRows = listOf(
                                PvpLeague.LITTLE to "Copinha",
                                PvpLeague.GREAT to "Great",
                                PvpLeague.ULTRA to "Ultra",
                                PvpLeague.MASTER to "Master"
                            )
                            val leagueColumnWidth = 68.dp
                            val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
                            val density = androidx.compose.ui.platform.LocalDensity.current
                            val speciesColumnWidths = pvpRankSpecies.associateWith { pokemonName ->
                                val titleWidth = textMeasurer.measure(
                                    com.mewname.app.domain.pokemonDisplayName(pokemonName),
                                    style = MaterialTheme.typography.labelSmall,
                                    softWrap = false
                                ).size.width
                                val rankWidth = leagueRows.maxOf { (league, _) ->
                                    val speciesRank = reviewData.familyPvpRanks.firstOrNull { sameRankSpecies(it.pokemonName, pokemonName) && it.league == league }
                                    val leagueRank = reviewData.pvpLeagueRanks.firstOrNull { it.league == league && sameRankSpecies(it.pokemonName, pokemonName) }
                                    val rank = if (speciesRank != null) speciesRank.rank else leagueRank?.rank
                                    textMeasurer.measure(rank?.toString() ?: "—", style = TextStyle(fontSize = if (glassStyle) 12.sp else 10.sp, fontWeight = if (glassStyle) FontWeight.Bold else FontWeight.Normal)).size.width
                                }
                                with(density) { maxOf(titleWidth, rankWidth).toDp() } + 16.dp
                            }
                            val tableWidth = speciesColumnWidths.values.fold(leagueColumnWidth) { total, width -> total + width } + (2.dp * pvpRankSpecies.size)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                Column(
                                    modifier = Modifier.width(tableWidth),
                                    verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Row(
                                            modifier = Modifier.width(leagueColumnWidth),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ReviewDataLabel(NamingField.PVP_LEAGUE.localizedLabel(language), Modifier.weight(1f))
                                            UnownHeaderIcon(
                                                selected = NamingField.PVP_LEAGUE in selectedDebugFields,
                                                onClick = {
                                                    selectedDebugFields = selectedDebugFields.toggleField(NamingField.PVP_LEAGUE)
                                                    showPvpHelp = !showPvpHelp
                                                },
                                                contentDescription = "Logs PvP"
                                            )
                                        }
                                        pvpRankSpecies.forEach { pokemonName ->
                                            Text(
                                                text = com.mewname.app.domain.pokemonDisplayName(pokemonName),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.width(speciesColumnWidths.getValue(pokemonName))
                                            )
                                        }
                                    }
                                    leagueRows.forEach { (league, leagueLabel) ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            CompactSelectableField(
                                                value = leagueLabel,
                                                active = reviewData.pvpLeague == league,
                                                onClick = { if (!derivedLoading) selectPvpLeague(league) },
                                                modifier = Modifier.width(leagueColumnWidth)
                                            )
                                            pvpRankSpecies.forEach { pokemonName ->
                                                val speciesRank = reviewData.familyPvpRanks.firstOrNull { sameRankSpecies(it.pokemonName, pokemonName) && it.league == league }
                                                val leagueRank = reviewData.pvpLeagueRanks.firstOrNull { it.league == league && sameRankSpecies(it.pokemonName, pokemonName) }
                                                val rank = if (speciesRank != null) speciesRank.rank else leagueRank?.rank
                                                val eligible = speciesRank?.eligible ?: leagueRank?.eligible ?: false
                                                val rankedPokemon = speciesRank?.pokemonName ?: leagueRank?.pokemonName ?: pokemonName
                                                CompactSelectableField(
                                                    value = rank?.toString() ?: "—",
                                                    active = reviewData.pvpLeague == league && reviewData.pvpRank == rank && sameRankSpecies(reviewData.pvpPokemonName, rankedPokemon),
                                                    struckThrough = (speciesRank != null || leagueRank != null) && !eligible,
                                                    onClick = {
                                                        if (!derivedLoading && rank != null) {
                                                            manualPvpSelection = true
                                                            draft = draft.copy(pvpLeague = league, pvpRank = rank, pvpPokemonName = rankedPokemon)
                                                        }
                                                    },
                                                    modifier = Modifier.width(speciesColumnWidths.getValue(pokemonName))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        if (logsEnabled && (showPvpHelp)) {
                            PvpHelpPanel(leagueRanks = reviewData.pvpLeagueRanks, speciesRanks = reviewData.familyPvpRanks)
                        }
                    }
                }
}
                        }
                        "pvp_moves" -> {
GlassFieldRow(weights = listOf(1f, 1f, .65f), legacySpacing = 2.dp) {
                    val fastMoveOptions = remember(moveSet.fastMoves, legacyMoveSymbol) {
                        moveDropdownOptions(moveSet.fastMoves, legacyMoveSymbol)
                    }
                    val chargedMoveOptions = remember(moveSet.chargedMoves, legacyMoveSymbol) {
                        moveDropdownOptions(moveSet.chargedMoves, legacyMoveSymbol)
                    }
                    MoveDropdownField(
                        label = lt(language, "Ataque rapido", "Fast move", "Ataque rapido"),
                        selectedValue = draft.selectedFastMove,
                        options = fastMoveOptions,
                        emptyLabel = unknownLabel,
                        onSelected = { moveName ->
                            draft = draft.copy(selectedFastMove = moveName).applySelectedLegacyMove(
                                selectedMoveName = moveName,
                                availableMoves = moveSet.fastMoves,
                                previewUsesLegacyMove = previewUsesLegacyMove
                            )
                        },
                        modifier = Modifier.weight(1f),
                        statusMessage = moveStatusMessage
                    )
                    MoveDropdownField(
                        label = lt(language, "Ataque carregado", "Charged move", "Ataque cargado"),
                        selectedValue = draft.selectedChargedMove,
                        options = chargedMoveOptions,
                        emptyLabel = unknownLabel,
                        onSelected = { moveName ->
                            draft = draft.copy(selectedChargedMove = moveName).applySelectedLegacyMove(
                                selectedMoveName = moveName,
                                availableMoves = moveSet.chargedMoves,
                                previewUsesLegacyMove = previewUsesLegacyMove
                            )
                        },
                        modifier = Modifier.weight(1f),
                        statusMessage = moveStatusMessage
                    )
                    Column(Modifier.weight(.65f)) {
                        FieldLabelRow(label = lt(language, "PvE (est.)", "PvE (est.)", "PvE (est.)"))
                        CompactTextInput(value = movesetRating?.label ?: "—", onValueChange = {}, readOnly = true,
                            modifier = Modifier.fillMaxWidth().clickable {
                                android.widget.Toast.makeText(context, lt(language,
                                    "Estimativa PvE: compara dano, energia, duração e bônus de tipo com os outros pares desta forma. A ≥90%, B ≥80%, C ≥70%, D ≥60%, E <60%. Não simula o adversário.",
                                    "PvE estimate: compares damage, energy, duration and STAB with this form's other pairs. A ≥90%, B ≥80%, C ≥70%, D ≥60%, E <60%. No opponent simulation.",
                                    "Estimación PvE: compara daño, energía, duración y bono de tipo con los pares de esta forma. A ≥90%, B ≥80%, C ≥70%, D ≥60%, E <60%. No simula al rival."), android.widget.Toast.LENGTH_LONG).show()
                            })
                    }
                }
                        }
                    }
                }
                if (logsEnabled && showPokemonHelp) PokemonHelpPanel(candyInfo = draft.candyDebugInfo, levelInfo = draft.levelDebugInfo,
                    genderInfo = draft.genderDebugInfo, uniqueFormInfo = draft.uniqueFormDebugInfo, bitmap = bitmap)
                if (logsEnabled && showIvHelp) IvHelpPanel(info = draft.ivDebugInfo, bitmap = bitmap)
            } else {
if (activeReviewTab == ReviewTab.BASIC) {
            Column(verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)) {
                GlassFieldRow(weights = listOf(2f, 1.4f, 1f), legacyAlignment = Alignment.Bottom) {
                    if (!glassStyle && NamingField.EVOLVE_MARKER in fields) {
                        Row(
                            modifier = Modifier.weight(2f),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            PokemonSuggestionField(
                                label = NamingField.POKEMON_NAME.localizedLabel(language),
                                value = draft.pokemonName.orEmpty(),
                                suggestions = pokemonSuggestions,
                                expanded = pokemonExpanded,
                                onExpandedChange = { pokemonExpanded = it },
                                onValueChange = { draft = draft.copy(pokemonName = it.ifBlank { null }) },
                                useOptionModal = glassStyle,
                                modifier = Modifier.weight(1f)
                            )
                            MarkerCheckboxField(
                                label = NamingField.EVOLVE_MARKER.localizedLabel(language),
                                checked = draft.shouldEvolve,
                                onCheckedChange = { draft = draft.copy(shouldEvolve = it) },
                                modifier = Modifier.width(52.dp)
                            )
                        }
                    } else {
                        PokemonSuggestionField(
                            label = NamingField.POKEMON_NAME.localizedLabel(language),
                            value = draft.pokemonName.orEmpty(),
                            suggestions = pokemonSuggestions,
                            expanded = pokemonExpanded,
                            onExpandedChange = { pokemonExpanded = it },
                            onValueChange = { draft = draft.copy(pokemonName = it.ifBlank { null }) },
                            useOptionModal = glassStyle,
                            modifier = Modifier.weight(2f)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(if (glassStyle) 1.4f else 1f),
                        verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)
                    ) {
                        FieldLabelRow(label = NamingField.GENDER.localizedLabel(language), trailing = {
                            UnownHeaderIcon(
                                selected = NamingField.GENDER in selectedDebugFields,
                                onClick = { selectedDebugFields = selectedDebugFields.toggleField(NamingField.GENDER); showPokemonHelp = !showPokemonHelp },
                                contentDescription = "Log de genero"
                            )
                        })
                        WeightedToggleRow(
                            items = listOf(
                                WeightedToggleItem(
                                    label = "♂",
                                    selected = draft.gender == Gender.MALE,
                                    onClick = {
                                        draft = draft.withSelectedGender(
                                            if (draft.gender == Gender.MALE) Gender.GENDERLESS else Gender.MALE
                                        )
                                    }
                                ),
                                WeightedToggleItem(
                                    label = "♀",
                                    selected = draft.gender == Gender.FEMALE,
                                    onClick = {
                                        draft = draft.withSelectedGender(
                                            if (draft.gender == Gender.FEMALE) Gender.GENDERLESS else Gender.FEMALE
                                        )
                                    }
                                )
                            )
                        )
                    }
                    CompactField(
                        label = NamingField.LEVEL.localizedLabel(language),
                        value = draft.level?.formatLevelDebug().orEmpty(),
                        onValueChange = { draft = draft.copy(level = it.replace(",", ".").toDoubleOrNull()) },
                        readOnly = true,
                        onClick = { showLevelPicker = true },
                        headerTrailing = {
                            UnownHeaderIcon(
                                selected = NamingField.LEVEL in selectedDebugFields,
                                onClick = {
                                    selectedDebugFields = selectedDebugFields.toggleField(NamingField.LEVEL)
                                    showPokemonHelp = !showPokemonHelp
                                },
                                contentDescription = "Log do Pokémon"
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (NamingField.CP in fields) {
                    ReviewTextRow {
                        if (NamingField.CP in fields) {
                            CompactField(
                                label = NamingField.CP.localizedLabel(language),
                                value = draft.cp?.toString().orEmpty(),
                                onValueChange = { draft = draft.copy(cp = it.toIntOrNull()) },
                                modifier = Modifier.weight(0.9f)
                            )
                        }
                    }
                }
                val isVivillonForm = isVivillonReviewFamily(draft.pokemonName)
                if (isVivillonForm || uniqueFormOptions.isNotEmpty()) {
                    GlassFieldRow {
                        SelectionDropdownField(
                            label = NamingField.UNIQUE_FORM.localizedLabel(language),
                            value = if (isVivillonForm) draft.vivillonPattern?.label ?: unknownLabel
                                else draft.uniqueForm ?: "-",
                            options = if (isVivillonForm) {
                                listOf(unknownLabel) + VivillonPattern.entries.map { it.label }
                            } else {
                                listOf("-") + uniqueFormOptions.map { it.label }
                            },
                            onSelected = { value ->
                                val selected = value.takeUnless { it == "-" }
                                draft = when {
                                    isVivillonForm -> draft.copy(
                                        vivillonPattern = VivillonPattern.entries.firstOrNull { it.label == value }
                                    )
                                    draft.pokemonName.equals("Unown", ignoreCase = true) -> draft.copy(
                                        uniqueForm = selected,
                                        unownLetter = selected
                                    )
                                    else -> draft.copy(uniqueForm = selected)
                                }
                            },
                            headerTrailing = if (isVivillonForm) {
                                {
                                    UnownHeaderIcon(
                                        selected = NamingField.VIVILLON_PATTERN in selectedDebugFields,
                                        onClick = {
                                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.VIVILLON_PATTERN)
                                            showVivillonHelp = !showVivillonHelp
                                        },
                                        contentDescription = "Log da forma única"
                                    )
                                }
                            } else null,
                            useOptionModal = glassStyle,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (isVivillonForm && logsEnabled && showVivillonHelp) {
                        VivillonHelpPanel(pattern = draft.vivillonPattern, info = draft.vivillonDebugInfo, bitmap = bitmap)
                    }
                }
                if (logsEnabled && (showPokemonHelp)) {
                    PokemonHelpPanel(
                        candyInfo = draft.candyDebugInfo,
                        levelInfo = draft.levelDebugInfo,
                        genderInfo = draft.genderDebugInfo,
                        uniqueFormInfo = draft.uniqueFormDebugInfo,
                        bitmap = bitmap
                    )
                }
            }
            }

            if (activeReviewTab == ReviewTab.BASIC) {
            if (NamingField.IV_PERCENT in fields || NamingField.IV_COMBINATION in fields) {
                Column(verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)) {
                    GlassFieldRow(weights = List(if (NamingField.IV_PERCENT in fields) 4 else 3) { 1f }, legacySpacing = 6.dp) {
                        if (NamingField.IV_PERCENT in fields) {
                            CompactField(
                                label = "IV %",
                                value = draft.ivPercent?.toString().orEmpty(),
                                onValueChange = { draft = draft.copy(ivPercent = it.toIntOrNull()?.coerceIn(0, 100)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        IvValueButton(
                            label = "Atk",
                            value = draft.attIv,
                            selected = activeIvPicker == "atk",
                            onClick = { activeIvPicker = if (activeIvPicker == "atk") null else "atk" },
                            modifier = Modifier.weight(1f)
                        )
                        IvValueButton(
                            label = "Def",
                            value = draft.defIv,
                            selected = activeIvPicker == "def",
                            onClick = { activeIvPicker = if (activeIvPicker == "def") null else "def" },
                            modifier = Modifier.weight(1f)
                        )
                        IvValueButton(
                            label = "HP",
                            value = draft.staIv,
                            selected = activeIvPicker == "hp",
                            onClick = { activeIvPicker = if (activeIvPicker == "hp") null else "hp" },
                            headerTrailing = {
                                UnownHeaderIcon(
                                    selected = NamingField.IV_COMBINATION in selectedDebugFields,
                                    onClick = {
                                        selectedDebugFields = selectedDebugFields.toggleField(NamingField.IV_COMBINATION)
                                        showIvHelp = !showIvHelp
                                    },
                                    contentDescription = "Log de IV"
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (logsEnabled && (showIvHelp)) {
                        IvHelpPanel(info = draft.ivDebugInfo, bitmap = bitmap)
                    }
                }
            }
            if (hasIvModeField) {
                GlassFieldRow(
                    weights = listOf(1f, 1f),
                    legacySpacing = 2.dp,
                    legacyAlignment = Alignment.Bottom
                ) {
                if (NamingField.MASTER_IV_BADGE in fields) {
                    val masterIvCombinations = remember(pvpFamilyCandidates, draft.pokemonName) {
                        masterIvBadgeCatalog.bestCombinations(context.applicationContext, pvpFamilyCandidates, draft.pokemonName)
                    }
                    val masterFamilyName = remember(pvpFamilyCandidates, draft.pokemonName) {
                        masterIvBadgeCatalog.combinationFamilyName(pvpFamilyCandidates, draft.pokemonName)
                    }
                    val masterIvList = listOf(98, 96, 93, 91).joinToString("\n") { percent ->
                        val combination = masterIvCombinations[percent]
                        if (combination == null) {
                            "$percent%: -"
                        } else {
                            "$percent%: ${combination.first}/${combination.second}/${combination.third}"
                        }
                    }
                    SelectionDropdownField(
                        label = "IV Master",
                        value = when (reviewData.masterIvBadgeMatch) {
                            true -> bestMasterLabel
                            false -> otherMasterLabel
                            null -> "-"
                        },
                        options = listOf("-", bestMasterLabel, otherMasterLabel),
                        onSelected = { value ->
                            manualMasterSelection = true
                            draft = draft.copy(
                                masterIvBadgeMatch = when (value) {
                                    bestMasterLabel -> true
                                    otherMasterLabel -> false
                                    else -> null
                                }
                            )
                        },
                        headerTrailing = {
                            UnownHeaderIcon(
                                selected = NamingField.MASTER_IV_BADGE in selectedDebugFields,
                                onClick = {
                                    selectedDebugFields = selectedDebugFields.toggleField(NamingField.MASTER_IV_BADGE)
                                },
                                contentDescription = "Selecionar log de IV Master"
                            )
                        },
                        modalMessage = lt(
                            language,
                            "Melhores combinações da família $masterFamilyName:\n$masterIvList",
                            "Best combinations for the $masterFamilyName family:\n$masterIvList",
                            "Mejores combinaciones de la familia $masterFamilyName:\n$masterIvList"
                        ),
                        verticalOptions = true,
                        centeredContent = true,
                        anchorBottom = true,
                        useOptionModal = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)
                ) {
                    FieldLabelRow(label = lt(language, "Forma", "Form", "Forma"))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            ReviewIvMode.SHADOW to "pvp/controls/shadow.png",
                            ReviewIvMode.PURIFIED to "pvp/controls/purified.png"
                        ).forEach { (mode, iconPath) ->
                            val selected = ivMode == mode
                            ToggleChip(
                                label = mode.localizedLabel(language),
                                selected = selected,
                                onClick = {
                                    val nextMode = if (selected) ReviewIvMode.NORMAL else mode
                                    if (ivMode != nextMode) derivedLoading = true
                                    ivMode = nextMode
                                    draft = draft.copy(
                                        isShadow = nextMode == ReviewIvMode.SHADOW,
                                        isPurified = nextMode == ReviewIvMode.PURIFIED
                                    )
                                },
                                compact = true,
                                iconAssetPath = iconPath,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                }
                if (!glassStyle && NamingField.PURIFY_MARKER in fields) {
                    MarkerCheckboxField(
                        label = NamingField.PURIFY_MARKER.localizedLabel(language),
                        checked = draft.shouldPurify,
                        onCheckedChange = { draft = draft.copy(shouldPurify = it) },
                        modifier = Modifier.width(56.dp)
                    )
                }
            }
            if (logsEnabled && !useLogSelectionModal && NamingField.MASTER_IV_BADGE in selectedDebugFields) {
                        reviewData.masterIvBadgeDebugInfo?.let { info ->
                            Text(
                                text = buildString {
                                    append("${lt(language, "Detectado", "Detected", "Detectado")}: ")
                                    append(
                                        when (info.isBestMatch) {
                                            true -> bestMasterLabel
                                            false -> otherMasterLabel
                                            null -> "-"
                                        }
                                    )
                                    if (info.expectedAttack != null && info.expectedDefense != null && info.expectedStamina != null) {
                                        append(" | ${lt(language, "Esperado", "Expected", "Esperado")}: ${info.expectedAttack}/${info.expectedDefense}/${info.expectedStamina}")
                                    }
                                    if (info.notes.isNotBlank()) {
                                        append(" | ${info.notes}")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
            }

            if (glassStyle && activeReviewTab == ReviewTab.BASIC &&
                (NamingField.EVOLVE_MARKER in fields || NamingField.PURIFY_MARKER in fields)) {
                GlassFieldRow {
                    if (NamingField.EVOLVE_MARKER in fields) {
                        ReviewSelectorButton(ReviewSelector.EVOLVE, NamingField.EVOLVE_MARKER.localizedLabel(language), draft.shouldEvolve,
                            { draft = draft.copy(shouldEvolve = it) }, Modifier.weight(1f))
                    }
                    if (NamingField.PURIFY_MARKER in fields) {
                        ReviewSelectorButton(ReviewSelector.PURIFY, NamingField.PURIFY_MARKER.localizedLabel(language), draft.shouldPurify,
                            { draft = draft.copy(shouldPurify = it) }, Modifier.weight(1f))
                    }
                }
            }

            val hasAttributeSection = listOf(
                NamingField.TYPE,
                NamingField.FAVORITE,
                NamingField.LUCKY
            ).any { it in fields }
            if (activeReviewTab == ReviewTab.EXTRAS) {
            if (hasAttributeSection) {
                GlassSection(verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)) {
                    FieldHeaderRow(
                        label = NamingField.TYPE.localizedLabel(language),
                        selected = NamingField.TYPE in selectedDebugFields,
                        onMarkerClick = {
                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.TYPE)
                            showAttributeHelp = !showAttributeHelp
                        }
                    )
                    ReviewTextRow {
                        var cellsInFirstRow = 0
                        if (NamingField.TYPE in fields) {
                            CompactField(
                                label = "",
                                value = draft.displayTypes(),
                                onValueChange = { value ->
                                    val parsed = parseTypesForReview(value)
                                    draft = draft.copy(
                                        type1 = parsed.firstOrNull(),
                                        type2 = parsed.getOrNull(1)
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            cellsInFirstRow++
                        }
                        if (NamingField.FAVORITE in fields) {
                            ToggleChip(
                                label = NamingField.FAVORITE.localizedLabel(language),
                                selected = draft.isFavorite,
                                onClick = { draft = draft.copy(isFavorite = !draft.isFavorite) },
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                            cellsInFirstRow++
                        }
                        if (NamingField.LUCKY in fields) {
                            ToggleChip(
                                label = NamingField.LUCKY.localizedLabel(language),
                                selected = draft.isLucky,
                                onClick = { draft = draft.copy(isLucky = !draft.isLucky) },
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                            cellsInFirstRow++
                        }
                        repeat((3 - cellsInFirstRow).coerceAtLeast(0)) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                    if (logsEnabled && (showAttributeHelp)) {
                        AttributeHelpPanel(
                            info = draft.attributeDebugInfo,
                            backgroundInfo = draft.backgroundDebugInfo,
                            type1 = draft.type1,
                            type2 = draft.type2,
                            isFavorite = draft.isFavorite,
                            isLucky = draft.isLucky,
                            isShadow = draft.isShadow,
                            isPurified = draft.isPurified
                        )
                    }
                }
            }
            }

            if (activeReviewTab == ReviewTab.EXTRAS) {
                // Keep every extra control in one measured block so no section is dropped by the overlay layout.
                Column(verticalArrangement = Arrangement.spacedBy(if (glassStyle) 2.dp else 4.dp)) {
                    GlassSection {
                    FieldHeaderRow(
                        label = NamingField.SIZE.localizedLabel(language),
                        selected = NamingField.SIZE in selectedDebugFields,
                        onMarkerClick = {
                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.SIZE)
                            showSizeHelp = !showSizeHelp
                        }
                    )
                    WeightedToggleRow(
                        items = visibleSizeOptions.map { size ->
                            val label = when (size) {
                                PokemonSize.XXS -> "XXS"
                                PokemonSize.XS -> "XS"
                                PokemonSize.XL -> "XL"
                                PokemonSize.XXL -> "XXL"
                                PokemonSize.NORMAL -> "Normal"
                            }
                            WeightedToggleItem(label, draft.size == size) {
                                draft = draft.copy(size = if (draft.size == size) PokemonSize.NORMAL else size)
                            }
                        }
                    )
                    if (logsEnabled && (showSizeHelp)) {
                        SizeHelpPanel(size = draft.size, info = draft.sizeDebugInfo)
                    }
                    }
                    ReviewTextRow {
                        if (reviewLayout.customized(ReviewSelector.ADVENTURE)) {
                            ReviewSelectorButton(ReviewSelector.ADVENTURE, NamingField.ADVENTURE_EFFECT.localizedLabel(language),
                                draft.hasAdventureEffect, { draft = draft.copy(hasAdventureEffect = it) }, Modifier.weight(1f))
                        } else LabeledToggleChipField(
                            label = lt(language, "Marcadores", "Markers", "Marcadores"),
                            chipLabel = NamingField.ADVENTURE_EFFECT.localizedLabel(language),
                            selected = draft.hasAdventureEffect,
                            onClick = { draft = draft.copy(hasAdventureEffect = !draft.hasAdventureEffect) },
                            headerSelected = NamingField.ADVENTURE_EFFECT in selectedDebugFields,
                            onHeaderClick = {
                                selectedDebugFields = selectedDebugFields.toggleField(NamingField.ADVENTURE_EFFECT)
                                showAdventureHelp = !showAdventureHelp
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (reviewLayout.customized(ReviewSelector.LEGACY)) {
                            ReviewSelectorButton(ReviewSelector.LEGACY, NamingField.LEGACY_MOVE.localizedLabel(language),
                                draft.hasLegacyMove, { draft = draft.copy(hasLegacyMove = it) }, Modifier.weight(1f))
                        } else LabeledToggleChipField(
                            label = NamingField.LEGACY_MOVE.localizedLabel(language),
                            chipLabel = draft.legacyDebugInfo?.matchedLegacyMove
                                ?.takeIf { it.isNotBlank() }
                                ?: NamingField.LEGACY_MOVE.localizedLabel(language),
                            selected = draft.hasLegacyMove,
                            onClick = { draft = draft.copy(hasLegacyMove = !draft.hasLegacyMove) },
                            headerSelected = NamingField.LEGACY_MOVE in selectedDebugFields,
                            onHeaderClick = {
                                selectedDebugFields = selectedDebugFields.toggleField(NamingField.LEGACY_MOVE)
                                showLegacyHelp = !showLegacyHelp
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (reviewLayout.backgroundPicker) {
                        SpecialBackgroundIconField(draft, backgroundChoices, { showBackgroundPicker = true })
                    } else GlassSection {
                        FieldHeaderRow(
                            label = NamingField.SPECIAL_BACKGROUND.localizedLabel(language),
                            selected = NamingField.SPECIAL_BACKGROUND in selectedDebugFields,
                            onMarkerClick = {
                                selectedDebugFields = selectedDebugFields.toggleField(NamingField.SPECIAL_BACKGROUND)
                                showBackgroundHelp = !showBackgroundHelp
                            }
                        )
                        val backgroundOptions = SpecialBackgroundType.entries
                        run {
                            backgroundOptions.chunked(3).forEachIndexed { rowIndex, row ->
                                if (rowIndex > 0) Spacer(Modifier.height(2.dp))
                                WeightedToggleRow(
                                    items = row.map { type ->
                                        val selected = draft.hasSpecialBackground &&
                                            (draft.specialBackgroundType ?: SpecialBackgroundType.SPECIAL) == type
                                        WeightedToggleItem(
                                            label = type.localizedLabel(language),
                                            selected = selected,
                                            onClick = { draft = draft.withBackgroundCategory(if (selected) null else type) }
                                        )
                                    }
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            SpecialBackgroundCustomRow(draft, backgroundChoices,
                                onSelect = { draft = draft.withBackground(context, it, backgroundLinkReference) },
                                onOpenPicker = { showBackgroundPicker = true })
                        }
                        if (logsEnabled && showBackgroundHelp) {
                            BackgroundHelpPanel(info = draft.backgroundDebugInfo)
                        }
                    }
                    GlassSection {
                    FieldHeaderRow(
                        label = NamingField.EVOLUTION_TYPE.localizedLabel(language),
                        selected = NamingField.EVOLUTION_TYPE in selectedDebugFields,
                        onMarkerClick = {
                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.EVOLUTION_TYPE)
                            showEvolutionHelp = !showEvolutionHelp
                        }
                    )
                    WeightedToggleRow(
                        items = listOf(
                            WeightedToggleItem("Baby", EvolutionFlag.BABY in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggleEvolutionStage(EvolutionFlag.BABY))
                            },
                            WeightedToggleItem(lt(language, "Estagio 1", "Stage 1", "Etapa 1"), EvolutionFlag.STAGE1 in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggleEvolutionStage(EvolutionFlag.STAGE1))
                            },
                            WeightedToggleItem(lt(language, "Estagio 2", "Stage 2", "Etapa 2"), EvolutionFlag.STAGE2 in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggleEvolutionStage(EvolutionFlag.STAGE2))
                            },
                            WeightedToggleItem("Mega", EvolutionFlag.MEGA in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.MEGA))
                            }
                        )
                    )
                    Spacer(Modifier.height(2.dp))
                    WeightedToggleRow(
                        items = listOf(
                            WeightedToggleItem("Dynamax", EvolutionFlag.DYNAMAX in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.DYNAMAX))
                            },
                            WeightedToggleItem("Gigantamax", EvolutionFlag.GIGANTAMAX in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.GIGANTAMAX))
                            },
                            WeightedToggleItem("Terastal", EvolutionFlag.TERASTRAL in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.TERASTRAL))
                            }
                        )
                    )
                    }
                }
            }

            if (false) {
                if (NamingField.SIZE in fields) {
                Column(verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)) {
                    FieldHeaderRow(
                        label = NamingField.SIZE.localizedLabel(language),
                        selected = NamingField.SIZE in selectedDebugFields,
                        onMarkerClick = {
                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.SIZE)
                            showSizeHelp = !showSizeHelp
                        }
                    )
                    WeightedToggleRow(
                        items = visibleSizeOptions.map { size ->
                            val label = when (size) {
                                PokemonSize.XXS -> "XXS"
                                PokemonSize.XS -> "XS"
                                PokemonSize.XL -> "XL"
                                PokemonSize.XXL -> "XXL"
                                PokemonSize.NORMAL -> "Normal"
                            }
                            WeightedToggleItem(
                                label = label,
                                selected = draft.size == size,
                                onClick = {
                                    draft = draft.copy(size = if (draft.size == size) PokemonSize.NORMAL else size)
                                }
                            )
                        }
                    )
                    if (logsEnabled && (showSizeHelp)) {
                        SizeHelpPanel(size = draft.size, info = draft.sizeDebugInfo)
                    }
                }
            }
            }
            if (activeReviewTab == ReviewTab.PVP) {
                PvpQuickControls(ivMode = ivMode, options = pvpOptions,
                    onModeChange = { selected ->
                        derivedLoading = true
                        ivMode = selected
                        draft = draft.applyIvMode(selected)
                    },
                    onOptionsChange = { selected ->
                        if (selected != pvpOptions) {
                            derivedLoading = true
                            pvpOptions = selected
                        }
                    })
                if (NamingField.PVP_LEAGUE in fields || NamingField.PVP_RANK in fields) {
                    GlassSection(verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)) {
                        if (derivedLoading) {
                            Text(
                                lt(language, "Recalculando rankings...", "Recalculating rankings...", "Recalculando rankings..."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (pvpRankSpecies.isEmpty()) {
                            if (NamingField.PVP_RANK in fields) {
                                CompactField(
                                    label = "",
                                    value = reviewData.pvpRank?.toString().orEmpty(),
                                    onValueChange = { draft = draft.copy(pvpRank = it.toIntOrNull()) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            val leagueRows = listOf(
                                PvpLeague.LITTLE to "Copinha",
                                PvpLeague.GREAT to "Great",
                                PvpLeague.ULTRA to "Ultra",
                                PvpLeague.MASTER to "Master"
                            )
                            val leagueColumnWidth = 68.dp
                            val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
                            val density = androidx.compose.ui.platform.LocalDensity.current
                            val speciesColumnWidths = pvpRankSpecies.associateWith { pokemonName ->
                                val titleWidth = textMeasurer.measure(
                                    com.mewname.app.domain.pokemonDisplayName(pokemonName),
                                    style = MaterialTheme.typography.labelSmall,
                                    softWrap = false
                                ).size.width
                                val rankWidth = leagueRows.maxOf { (league, _) ->
                                    val speciesRank = reviewData.familyPvpRanks.firstOrNull { sameRankSpecies(it.pokemonName, pokemonName) && it.league == league }
                                    val leagueRank = reviewData.pvpLeagueRanks.firstOrNull { it.league == league && sameRankSpecies(it.pokemonName, pokemonName) }
                                    val rank = if (speciesRank != null) speciesRank.rank else leagueRank?.rank
                                    textMeasurer.measure(rank?.toString() ?: "—", style = TextStyle(fontSize = if (glassStyle) 12.sp else 10.sp, fontWeight = if (glassStyle) FontWeight.Bold else FontWeight.Normal)).size.width
                                }
                                with(density) { maxOf(titleWidth, rankWidth).toDp() } + 16.dp
                            }
                            val tableWidth = speciesColumnWidths.values.fold(leagueColumnWidth) { total, width -> total + width } + (2.dp * pvpRankSpecies.size)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                Column(
                                    modifier = Modifier.width(tableWidth),
                                    verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Row(
                                            modifier = Modifier.width(leagueColumnWidth),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ReviewDataLabel(NamingField.PVP_LEAGUE.localizedLabel(language), Modifier.weight(1f))
                                            UnownHeaderIcon(
                                                selected = NamingField.PVP_LEAGUE in selectedDebugFields,
                                                onClick = {
                                                    selectedDebugFields = selectedDebugFields.toggleField(NamingField.PVP_LEAGUE)
                                                    showPvpHelp = !showPvpHelp
                                                },
                                                contentDescription = "Logs PvP"
                                            )
                                        }
                                        pvpRankSpecies.forEach { pokemonName ->
                                            Text(
                                                text = com.mewname.app.domain.pokemonDisplayName(pokemonName),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.width(speciesColumnWidths.getValue(pokemonName))
                                            )
                                        }
                                    }
                                    leagueRows.forEach { (league, leagueLabel) ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            CompactSelectableField(
                                                value = leagueLabel,
                                                active = reviewData.pvpLeague == league,
                                                onClick = { if (!derivedLoading) selectPvpLeague(league) },
                                                modifier = Modifier.width(leagueColumnWidth)
                                            )
                                            pvpRankSpecies.forEach { pokemonName ->
                                                val speciesRank = reviewData.familyPvpRanks.firstOrNull { sameRankSpecies(it.pokemonName, pokemonName) && it.league == league }
                                                val leagueRank = reviewData.pvpLeagueRanks.firstOrNull { it.league == league && sameRankSpecies(it.pokemonName, pokemonName) }
                                                val rank = if (speciesRank != null) speciesRank.rank else leagueRank?.rank
                                                val eligible = speciesRank?.eligible ?: leagueRank?.eligible ?: false
                                                val rankedPokemon = speciesRank?.pokemonName ?: leagueRank?.pokemonName ?: pokemonName
                                                CompactSelectableField(
                                                    value = rank?.toString() ?: "—",
                                                    active = reviewData.pvpLeague == league && reviewData.pvpRank == rank && sameRankSpecies(reviewData.pvpPokemonName, rankedPokemon),
                                                    struckThrough = (speciesRank != null || leagueRank != null) && !eligible,
                                                    onClick = {
                                                        if (!derivedLoading && rank != null) {
                                                            manualPvpSelection = true
                                                            draft = draft.copy(pvpLeague = league, pvpRank = rank, pvpPokemonName = rankedPokemon)
                                                        }
                                                    },
                                                    modifier = Modifier.width(speciesColumnWidths.getValue(pokemonName))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        if (logsEnabled && (showPvpHelp)) {
                            PvpHelpPanel(leagueRanks = reviewData.pvpLeagueRanks, speciesRanks = reviewData.familyPvpRanks)
                        }
                    }
                }

                GlassFieldRow(weights = listOf(1f, 1f, .65f), legacySpacing = 2.dp) {
                    val fastMoveOptions = remember(moveSet.fastMoves, legacyMoveSymbol) {
                        moveDropdownOptions(moveSet.fastMoves, legacyMoveSymbol)
                    }
                    val chargedMoveOptions = remember(moveSet.chargedMoves, legacyMoveSymbol) {
                        moveDropdownOptions(moveSet.chargedMoves, legacyMoveSymbol)
                    }
                    MoveDropdownField(
                        label = lt(language, "Ataque rapido", "Fast move", "Ataque rapido"),
                        selectedValue = draft.selectedFastMove,
                        options = fastMoveOptions,
                        emptyLabel = unknownLabel,
                        onSelected = { moveName ->
                            draft = draft.copy(selectedFastMove = moveName).applySelectedLegacyMove(
                                selectedMoveName = moveName,
                                availableMoves = moveSet.fastMoves,
                                previewUsesLegacyMove = previewUsesLegacyMove
                            )
                        },
                        modifier = Modifier.weight(1f),
                        statusMessage = moveStatusMessage
                    )
                    MoveDropdownField(
                        label = lt(language, "Ataque carregado", "Charged move", "Ataque cargado"),
                        selectedValue = draft.selectedChargedMove,
                        options = chargedMoveOptions,
                        emptyLabel = unknownLabel,
                        onSelected = { moveName ->
                            draft = draft.copy(selectedChargedMove = moveName).applySelectedLegacyMove(
                                selectedMoveName = moveName,
                                availableMoves = moveSet.chargedMoves,
                                previewUsesLegacyMove = previewUsesLegacyMove
                            )
                        },
                        modifier = Modifier.weight(1f),
                        statusMessage = moveStatusMessage
                    )
                    Column(Modifier.weight(.65f)) {
                        FieldLabelRow(label = lt(language, "PvE (est.)", "PvE (est.)", "PvE (est.)"))
                        CompactTextInput(value = movesetRating?.label ?: "—", onValueChange = {}, readOnly = true,
                            modifier = Modifier.fillMaxWidth().clickable {
                                android.widget.Toast.makeText(context, lt(language,
                                    "Estimativa PvE: compara dano, energia, duração e bônus de tipo com os outros pares desta forma. A ≥90%, B ≥80%, C ≥70%, D ≥60%, E <60%. Não simula o adversário.",
                                    "PvE estimate: compares damage, energy, duration and STAB with this form's other pairs. A ≥90%, B ≥80%, C ≥70%, D ≥60%, E <60%. No opponent simulation.",
                                    "Estimación PvE: compara daño, energía, duración y bono de tipo con los pares de esta forma. A ≥90%, B ≥80%, C ≥70%, D ≥60%, E <60%. No simula al rival."), android.widget.Toast.LENGTH_LONG).show()
                            })
                    }
                }
            }
            val hasBooleanSection = listOf(
                NamingField.SPECIAL_BACKGROUND,
                NamingField.ADVENTURE_EFFECT,
                NamingField.LEGACY_MOVE,
                NamingField.LEGACY_MOVE_NAME
            ).any { it in extrasFields }
            if (false) {
            if (hasBooleanSection) {
                Column(verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                        val markerSectionSelected = NamingField.SPECIAL_BACKGROUND in selectedDebugFields
                        val toggleMarkerSection = {
                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.SPECIAL_BACKGROUND)
                            showBackgroundHelp = !showBackgroundHelp
                        }
                        if (NamingField.SPECIAL_BACKGROUND in extrasFields) {
                            SelectionDropdownField(
                                label = NamingField.SPECIAL_BACKGROUND.localizedLabel(language),
                                value = draft.specialBackgroundSelectionLabel(language),
                                options = specialBackgroundSelectionOptions(language),
                                onSelected = { value ->
                                    val selectedType = specialBackgroundTypeFromSelection(value, language)
                                    draft = if (selectedType == null) {
                                        draft.copy(
                                            hasSpecialBackground = false,
                                            specialBackgroundType = null
                                        )
                                    } else {
                                        draft.copy(
                                            hasSpecialBackground = true,
                                            specialBackgroundType = selectedType
                                        )
                                    }
                                },
                            useOptionModal = glassStyle,
                                modifier = Modifier.width(112.dp)
                            )
                        }
                        if (NamingField.ADVENTURE_EFFECT in extrasFields) {
                            LabeledToggleChipField(
                                label = lt(language, "Marcadores", "Markers", "Marcadores"),
                                chipLabel = NamingField.ADVENTURE_EFFECT.localizedLabel(language),
                                selected = draft.hasAdventureEffect,
                                onClick = { draft = draft.copy(hasAdventureEffect = !draft.hasAdventureEffect) },
                                headerSelected = markerSectionSelected,
                                onHeaderClick = toggleMarkerSection,
                                modifier = Modifier.width(112.dp)
                            )
                        } else if (NamingField.LEGACY_MOVE in extrasFields) {
                            FieldHeaderSpacer(
                                label = lt(language, "Marcadores", "Markers", "Marcadores"),
                                selected = markerSectionSelected,
                                onMarkerClick = toggleMarkerSection,
                                modifier = Modifier.width(112.dp)
                            )
                        }
                        if (NamingField.LEGACY_MOVE in extrasFields) {
                            val legacyMoveLabel = draft.legacyDebugInfo
                                ?.matchedLegacyMove
                                ?.takeIf { it.isNotBlank() }
                                ?: NamingField.LEGACY_MOVE.localizedLabel(language)
                            LabeledToggleChipField(
                                label = NamingField.LEGACY_MOVE.localizedLabel(language),
                                chipLabel = legacyMoveLabel,
                                selected = draft.hasLegacyMove,
                                onClick = { draft = draft.copy(hasLegacyMove = !draft.hasLegacyMove) },
                                headerSelected = NamingField.LEGACY_MOVE in selectedDebugFields,
                                onHeaderClick = {
                                    selectedDebugFields = selectedDebugFields.toggleField(NamingField.LEGACY_MOVE)
                                    showLegacyHelp = !showLegacyHelp
                                },
                                modifier = Modifier.width(112.dp)
                            )
                        }
                    }
                    if (NamingField.LEGACY_MOVE_NAME in extrasFields) {
                        CompactField(
                            label = NamingField.LEGACY_MOVE_NAME.localizedLabel(language),
                            value = draft.legacyDebugInfo?.matchedLegacyMove.orEmpty(),
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (logsEnabled && (showBackgroundHelp)) {
                        BackgroundHelpPanel(info = draft.backgroundDebugInfo)
                    }
                    if (logsEnabled && (showAdventureHelp || showBackgroundHelp)) {
                        AdventureEffectHelpPanel(info = draft.adventureEffectDebugInfo)
                    }
                    if (logsEnabled && (showLegacyHelp || showBackgroundHelp)) {
                        LegacyHelpPanel(info = draft.legacyDebugInfo)
                    }
                }
            }

            if (NamingField.EVOLUTION_TYPE in extrasFields) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FieldHeaderRow(
                        label = NamingField.EVOLUTION_TYPE.localizedLabel(language),
                        selected = NamingField.EVOLUTION_TYPE in selectedDebugFields,
                        onMarkerClick = {
                            selectedDebugFields = selectedDebugFields.toggleField(NamingField.EVOLUTION_TYPE)
                            showEvolutionHelp = !showEvolutionHelp
                        }
                    )
                    WeightedToggleRow(
                        items = listOf(
                            WeightedToggleItem("Baby", EvolutionFlag.BABY in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggleEvolutionStage(EvolutionFlag.BABY))
                            },
                            WeightedToggleItem(lt(language, "Estagio 1", "Stage 1", "Etapa 1"), EvolutionFlag.STAGE1 in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggleEvolutionStage(EvolutionFlag.STAGE1))
                            },
                            WeightedToggleItem(lt(language, "Estagio 2", "Stage 2", "Etapa 2"), EvolutionFlag.STAGE2 in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggleEvolutionStage(EvolutionFlag.STAGE2))
                            },
                            WeightedToggleItem("Mega", EvolutionFlag.MEGA in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.MEGA))
                            }
                        )
                    )
                    WeightedToggleRow(
                        items = listOf(
                            WeightedToggleItem("Dynamax", EvolutionFlag.DYNAMAX in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.DYNAMAX))
                            },
                            WeightedToggleItem("Gigantamax", EvolutionFlag.GIGANTAMAX in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.GIGANTAMAX))
                            },
                            WeightedToggleItem("Terastal", EvolutionFlag.TERASTRAL in draft.evolutionFlags) {
                                draft = draft.copy(evolutionFlags = draft.evolutionFlags.toggle(EvolutionFlag.TERASTRAL))
                            }
                        )
                    )
                    if (logsEnabled && (showEvolutionHelp)) {
                        EvolutionIconHelpPanel(info = draft.evolutionIconDebugInfo)
                    }
                }
            }
            }

                }


                        }
}
        }
        }
        }
        CompositionLocalProvider(LocalGlassReviewStyle provides glassStyle, LocalGlassCapture provides bitmap) {
        if (logOptionsEnabled() && showLogSelection && useLogSelectionModal) {
            Box(Modifier.fillMaxSize().clickable { showLogSelection = false }.padding(12.dp), contentAlignment = Alignment.Center) {
                ReviewLogSelectionModal(
                    language = language,
                    selected = selectedDebugFields,
                    onSelectionChange = { selectedDebugFields = it },
                    includeOcr = includeLogOcr, onIncludeOcrChange = { includeLogOcr = it },
                    includeNames = includeLogNames, onIncludeNamesChange = { includeLogNames = it },
                    onDismiss = { showLogSelection = false },
                    onExport = {
                        if (selectedDebugFields.isNotEmpty()) {
                            showLogSelection = false
                            onExportLog?.invoke(ReviewLogRequest(selectedDebugFields, includeLogOcr, includeLogNames), reviewData)
                        }
                    }
                )
            }
        }
        if (showBackgroundPicker) {
            Box(Modifier.fillMaxWidth().fillMaxHeight().clickable { showBackgroundPicker = false }.padding(12.dp),
                contentAlignment = Alignment.Center) {
                SpecialBackgroundPickerModal(draft, backgroundChoices,
                    onDismiss = { showBackgroundPicker = false },
                    onSelectCategory = { type -> draft = draft.withBackgroundCategory(type); showBackgroundPicker = false },
                    onSelect = { choice ->
                        draft = draft.withBackground(context, choice, backgroundLinkReference)
                        showBackgroundPicker = false
                    },
                    categories = reviewLayout.ordered(SpecialBackgroundType.entries.map { ReviewSelector.valueOf("BG_${it.name}") })
                        .map { SpecialBackgroundType.valueOf(it.name.removePrefix("BG_")) })
            }
        }
        activeOptionPicker?.current()?.let { picker ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .clickable { activeOptionPicker = null }
                    .padding(12.dp),
                contentAlignment = if (picker.centeredContent && !picker.anchorBottom) Alignment.Center else Alignment.BottomCenter
            ) {
                SelectionModalDialog(
                    title = picker.title,
                    options = picker.options,
                    selectedValue = picker.selectedValue,
                    message = picker.message,
                    moveOptions = picker.moveOptions,
                    onDismiss = { activeOptionPicker = null },
                    onOptionSelected = { option ->
                        picker.onOptionSelected(option)
                        activeOptionPicker = null
                    },
                    verticalOptions = picker.verticalOptions,
                    centeredContent = picker.centeredContent
                )
            }
        }
        if (activeIvPicker != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { activeIvPicker = null }
                    .padding(12.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                IvPickerModal(
                    title = when (activeIvPicker) {
                        "atk" -> "Selecionar Atk"
                        "def" -> "Selecionar Def"
                        else -> "Selecionar HP"
                    },
                    currentValue = when (activeIvPicker) {
                        "atk" -> draft.attIv
                        "def" -> draft.defIv
                        else -> draft.staIv
                    },
                    onValueSelected = { selected ->
                        when (activeIvPicker) {
                            "atk" -> baseAttackIv = displayIvToBaseIv(selected, ivMode, initialData.isPurified)
                            "def" -> baseDefenseIv = displayIvToBaseIv(selected, ivMode, initialData.isPurified)
                            else -> baseStaminaIv = displayIvToBaseIv(selected, ivMode, initialData.isPurified)
                        }
                        draft = when (activeIvPicker) {
                            "atk" -> draft.copy(attIv = effectiveIvForMode(baseAttackIv, ivMode, initialData.isPurified))
                            "def" -> draft.copy(defIv = effectiveIvForMode(baseDefenseIv, ivMode, initialData.isPurified))
                            else -> draft.copy(staIv = effectiveIvForMode(baseStaminaIv, ivMode, initialData.isPurified))
                        }.recalculateIvPercent()
                        activeIvPicker = null
                    },
                    onDismiss = { activeIvPicker = null }
                )
            }
        }
        if (showLevelPicker) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { showLevelPicker = false }
                    .padding(12.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                LevelPickerDialog(
                context = context,
                language = language,
                pokemonName = draft.pokemonName ?: draft.candyFamilyName,
                level = draft.level,
                sourceLevel = initialData.level,
                captureLevel = powerUpCaptureLevel,
                onCaptureLevelSelected = { powerUpCaptureLevel = it },
                isLucky = draft.isLucky,
                isShadow = draft.isShadow,
                isPurified = draft.isPurified,
                attack = draft.attIv,
                defense = draft.defIv,
                stamina = draft.staIv,
                rankCalculator = pvpRankCalculator,
                onDismiss = { showLevelPicker = false },
                onLevelSelected = { level ->
                    draft = draft.copy(level = level)
                    showLevelPicker = false
                }
                )
            }
        }
        }
    }
}
}

@Composable
private fun PokemonHelpPanel(
    candyInfo: CandyDebugInfo?,
    levelInfo: LevelDebugInfo?,
    genderInfo: GenderDebugInfo?,
    uniqueFormInfo: com.mewname.app.model.UniqueFormDebugInfo?,
    bitmap: Bitmap?
) {
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Leitura do Pokémon", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text("Nível final: ${levelInfo?.finalLevel?.formatLevelDebug() ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Fonte do nível: ${levelInfo?.source ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Nível OCR: ${levelInfo?.ocrLevel?.formatLevelDebug() ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Nível curva CP: ${levelInfo?.curveLevel?.formatLevelDebug() ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Pokémon base: ${levelInfo?.pokemonName ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("CP usado: ${levelInfo?.cp ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("IVs usados: ${levelInfo?.attackIv ?: "-"}/${levelInfo?.defenseIv ?: "-"}/${levelInfo?.staminaIv ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Gênero detectado: ${when (genderInfo?.detectedGender) {
                Gender.MALE -> "♂"
                Gender.FEMALE -> "♀"
                Gender.GENDERLESS -> "Sem genero (catalogo ou selecao)"
                else -> "-"
            }}", style = MaterialTheme.typography.bodySmall)
            Text("Origem: ${genderInfo?.source ?: "nao registrada"}; linhas examinadas: ${genderInfo?.candidateLines?.joinToString(" | ") ?: "-"}", style = MaterialTheme.typography.bodySmall)
            genderInfo?.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                Text("Obs gênero: $notes", style = MaterialTheme.typography.bodySmall)
            }
            Text("Linhas na região de doces: ${candyInfo?.regionLineCount ?: 0}", style = MaterialTheme.typography.bodySmall)
            Text("Linha encontrada: ${candyInfo?.matchedLine ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Família extraída: ${candyInfo?.extractedFamilyRaw ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Família resolvida: ${candyInfo?.resolvedFamilyName ?: "-"}", style = MaterialTheme.typography.bodySmall)
            if (uniqueFormInfo != null) {
                Text("Forma única: ${uniqueFormInfo.bestLabel ?: "-"}", style = MaterialTheme.typography.bodySmall)
                Text("Categoria: ${uniqueFormInfo.category ?: "-"}", style = MaterialTheme.typography.bodySmall)
                Text("Melhor arquivo: ${uniqueFormInfo.bestReferenceName ?: "-"}", style = MaterialTheme.typography.bodySmall)
                Text("Distância: ${uniqueFormInfo.bestDistance?.formatDebugDouble() ?: "-"}", style = MaterialTheme.typography.bodySmall)
                Text("Aceita: ${uniqueFormInfo.accepted}", style = MaterialTheme.typography.bodySmall)
                uniqueFormInfo.notes.takeIf { it.isNotBlank() }?.let { notes ->
                    Text("Obs forma única: $notes", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!candyInfo?.regionLines.isNullOrEmpty()) {
                Text("Linhas lidas:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                candyInfo?.regionLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!levelInfo?.notes.isNullOrBlank()) {
                Text("Obs nível: ${levelInfo?.notes}", style = MaterialTheme.typography.bodySmall)
            }
            if (!candyInfo?.notes.isNullOrBlank()) {
                Text("Obs doces: ${candyInfo?.notes}", style = MaterialTheme.typography.bodySmall)
            }
            if (bitmap != null && (genderInfo?.iconRect != null || !uniqueFormInfo?.candidateRects.isNullOrEmpty())) {
                PokemonVisualDebugOverlay(bitmap = bitmap, genderInfo = genderInfo, uniqueFormInfo = uniqueFormInfo)
            }
        }
    }
}

@Composable
private fun AdventureEffectHelpPanel(info: AdventureEffectDebugInfo?) {
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Leitura do efeito de aventura", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text("Pokémon base: ${info?.matchedPokemon ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Keyword encontrada: ${info?.matchedKeyword ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Golpe encontrado: ${info?.matchedMove ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Efeito encontrado: ${info?.matchedEffectName ?: "-"}", style = MaterialTheme.typography.bodySmall)
            if (!info?.extractedMoves.isNullOrEmpty()) {
                Text("Golpes extraídos:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.extractedMoves?.forEach { move ->
                    Text("- $move", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.moveRegionLines.isNullOrEmpty()) {
                Text("Linhas da área de movimentos:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.moveRegionLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.upperBadgeLines.isNullOrEmpty()) {
                Text("Linhas da área superior:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.upperBadgeLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.notes.isNullOrBlank()) {
                Text("Obs: ${info?.notes}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun LegacyHelpPanel(info: LegacyDebugInfo?) {
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Leitura do ataque legado", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text("Pokémon base: ${info?.matchedAgainstPokemon ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Keyword encontrada: ${info?.matchedKeyword ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Golpe legado sugerido/detectado: ${info?.matchedLegacyMove ?: "-"}", style = MaterialTheme.typography.bodySmall)
            if (!info?.extractedMoves.isNullOrEmpty()) {
                Text("Golpes extraidos:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.extractedMoves?.forEach { move ->
                    Text("- $move", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.moveRegionLines.isNullOrEmpty()) {
                Text("Linhas da área de movimentos:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.moveRegionLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.notes.isNullOrBlank()) {
                Text("Obs: ${info?.notes}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AttributeHelpPanel(
    info: AttributeDebugInfo?,
    backgroundInfo: BackgroundDebugInfo?,
    type1: String?,
    type2: String?,
    isFavorite: Boolean,
    isLucky: Boolean,
    isShadow: Boolean,
    isPurified: Boolean
) {
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Log dos atributos", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text("Tipo final: ${listOfNotNull(type1, type2).joinToString("/").ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
            Text("Tipos detectados: ${info?.detectedTypes?.joinToString("/")?.ifBlank { "-" } ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Linhas do tipo: ${info?.typeRegionLines?.joinToString(" | ")?.ifBlank { "-" } ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Favorito: $isFavorite", style = MaterialTheme.typography.bodySmall)
            Text("Estrela amarela: ${info?.favoriteFilledMatch ?: false}", style = MaterialTheme.typography.bodySmall)
            Text("Razão amarela: ${info?.favoriteYellowRatio?.formatDebugDouble() ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Sortudo: $isLucky", style = MaterialTheme.typography.bodySmall)
            Text("Sombrio: $isShadow", style = MaterialTheme.typography.bodySmall)
            Text("Purificado: $isPurified", style = MaterialTheme.typography.bodySmall)
            Text(
                "Sinais extra: sortudoTexto=${backgroundInfo?.luckyTextMatch ?: false} sortudoVisual=${backgroundInfo?.luckyVisualMatch ?: false} sombraTexto=${backgroundInfo?.shadowTextMatch ?: false} sombraParticulas=${backgroundInfo?.shadowParticleMatch ?: false} sombraTextura=${backgroundInfo?.shadowTextureMatch ?: false}",
                style = MaterialTheme.typography.bodySmall
            )
            info?.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                Text("Obs: $notes", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PokemonVisualDebugOverlay(
    bitmap: Bitmap,
    genderInfo: GenderDebugInfo?,
    uniqueFormInfo: com.mewname.app.model.UniqueFormDebugInfo?
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val aspectRatio = remember(bitmap) { bitmap.width.toFloat() / bitmap.height.toFloat() }
    val shape = RoundedCornerShape(12.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Mapa da leitura", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), shape)
                .heightIn(min = 160.dp)
                .aspectRatio(aspectRatio)
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Debug visual do Pokémon",
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.FillBounds
            )
            Canvas(modifier = Modifier.matchParentSize()) {
                uniqueFormInfo?.candidateRects?.forEach { rect ->
                    drawDebugRect(rect, Color(0xFFFFC107))
                }
                drawDebugRect(uniqueFormInfo?.bestCandidateRect, Color.Magenta)
                drawDebugRect(genderInfo?.iconRect, Color(0xFF42A5F5))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!uniqueFormInfo?.candidateRects.isNullOrEmpty()) {
                DebugLegendChip("Candidatos forma", Color(0xFFFFC107))
            }
            if (uniqueFormInfo?.bestCandidateRect != null) {
                DebugLegendChip("Melhor forma", Color.Magenta)
            }
            if (genderInfo?.iconRect != null) {
                DebugLegendChip("Ícone gênero", Color(0xFF42A5F5))
            }
        }
    }
}

@Composable
private fun BackgroundHelpPanel(info: BackgroundDebugInfo?) {
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Leitura do background", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text("Texto casou: ${info?.textMatch ?: false}", style = MaterialTheme.typography.bodySmall)
            Text("Topo/meta casou: ${info?.topRegionMatch ?: false}", style = MaterialTheme.typography.bodySmall)
            Text("Matcher referencia: ${info?.referenceDecision?.toString() ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Melhor referencia: ${info?.referenceName ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Distancia: ${info?.referenceDistance?.formatDebugDouble() ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Melhor special: ${info?.specialReferenceName ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Distancia special: ${info?.specialReferenceDistance?.formatDebugDouble() ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Fallback por cor: ${info?.colorFallbackMatch ?: false}", style = MaterialTheme.typography.bodySmall)
            if (!info?.topRegionLines.isNullOrEmpty()) {
                Text("Linhas do topo:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.topRegionLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.bottomRegionLines.isNullOrEmpty()) {
                Text("Linhas do rodape:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.bottomRegionLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.notes.isNullOrBlank()) {
                Text("Obs: ${info?.notes}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun EvolutionIconHelpPanel(info: EvolutionIconDebugInfo?) {
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Leitura dos ícones", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text("Mega: ${info?.megaKeyword ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Gigantamax: ${info?.gigantamaxKeyword ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Dynamax: ${info?.dynamaxKeyword ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Flags detectadas: ${info?.detectedFlags?.joinToString(", ").orEmpty().ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
            if (!info?.titleLines.isNullOrEmpty()) {
                Text("Linhas do topo:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.titleLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.badgeLines.isNullOrEmpty()) {
                Text("Linhas do badge:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.badgeLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.centerLines.isNullOrEmpty()) {
                Text("Linhas centrais:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.centerLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.actionLines.isNullOrEmpty()) {
                Text("Linhas de ação:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                info?.actionLines?.forEach { line ->
                    Text("- $line", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!info?.notes.isNullOrBlank()) {
                Text("Obs: ${info?.notes}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SuggestedNamesBlock(
    suggestions: List<Pair<String, String>>,
    language: AppLanguage,
    onSuggestionSelected: (String) -> Unit,
    onCancel: () -> Unit,
    onExportLog: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Surface(
        modifier = modifier,
        color = if (LocalGlassReviewStyle.current) Color.Transparent else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.26f),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (LocalGlassReviewStyle.current) 5.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    lt(language, "Nomes sugeridos", "Suggested names", "Nombres sugeridos"),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (logOptionsEnabled() && onExportLog != null) {
                    TextButton(
                        onClick = onExportLog,
                        modifier = Modifier.align(Alignment.CenterStart).width(48.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) {
                        Text("Log", style = MaterialTheme.typography.labelLarge)
                    }
                }
                IconButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(AppIcons.Close, contentDescription = lt(language, "Cancelar", "Cancel", "Cancelar"), modifier = Modifier.size(22.dp))
                }
            }
            if (suggestions.isEmpty()) {
                Text(
                    lt(
                        language,
                        "Nenhum nome foi gerado com os dados atuais.",
                        "No name was generated with the current data.",
                        "No se genero ningun nombre con los datos actuales."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    suggestions.forEach { (configName, generatedName) ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    clipboard.setText(AnnotatedString(generatedName))
                                    Toast.makeText(context, lt(language, "Copiado!", "Copied!", "¡Copiado!"), Toast.LENGTH_SHORT).show()
                                    onSuggestionSelected(generatedName)
                                },
                            shape = RoundedCornerShape(if (LocalGlassReviewStyle.current) 14.dp else 8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = if (LocalGlassReviewStyle.current) 0.60f else 0.90f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (LocalGlassReviewStyle.current) LocalAppAppearance.current.border else MaterialTheme.colorScheme.outline.copy(alpha = 0.50f)
                            )
                        ) {
                            if (LocalGlassReviewStyle.current) {
                                Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(configName, Modifier.weight(0.8f), style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(generatedName, Modifier.weight(1.8f), style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            } else Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(if (LocalGlassFieldGroup.current) 0.dp else 2.dp)
                            ) {
                                Text(
                                    configName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    generatedName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IvHelpPanel(
    info: IvDebugInfo?,
    bitmap: Bitmap?
) {
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(9.dp)
        ) {
            Text("Leitura do IV", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
            Text("Appraisal detectada: ${info?.appraisalDetected ?: false}", style = MaterialTheme.typography.bodySmall)
            Text("Barras detectadas: ${info?.detectedBars ?: 0}", style = MaterialTheme.typography.bodySmall)
            Text("Confiavel: ${info?.reliable ?: false}", style = MaterialTheme.typography.bodySmall)
            Text("Atk ratio: ${info?.attackRatio?.formatDebug() ?: "-"} -> ${info?.attackDetected ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Def ratio: ${info?.defenseRatio?.formatDebug() ?: "-"} -> ${info?.defenseDetected ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("HP ratio: ${info?.staminaRatio?.formatDebug() ?: "-"} -> ${info?.staminaDetected ?: "-"}", style = MaterialTheme.typography.bodySmall)
            info?.attackMeasurementDebug?.takeIf { it.isNotBlank() }?.let { debug ->
                Text("Atk dbg: $debug", style = MaterialTheme.typography.bodySmall)
            }
            info?.defenseMeasurementDebug?.takeIf { it.isNotBlank() }?.let { debug ->
                Text("Def dbg: $debug", style = MaterialTheme.typography.bodySmall)
            }
            info?.staminaMeasurementDebug?.takeIf { it.isNotBlank() }?.let { debug ->
                Text("HP dbg: $debug", style = MaterialTheme.typography.bodySmall)
            }
            Text("IV OCR: ${info?.percentFromOcr ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("IV final: ${info?.percentFinal ?: "-"}", style = MaterialTheme.typography.bodySmall)
            if (bitmap != null && info != null) {
                debugRectSummary("Painel", info.appraisalPanelRect, bitmap)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                debugRectSummary("Atk", info.attackBarRect, bitmap)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                debugRectSummary("Def", info.defenseBarRect, bitmap)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                debugRectSummary("HP", info.staminaBarRect, bitmap)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                IvDebugOverlay(bitmap = bitmap, info = info)
            }
            info?.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                Text("Obs: $notes", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IvDebugOverlay(
    bitmap: Bitmap,
    info: IvDebugInfo
) {
    val hasAnyRect = info.appraisalPanelRect != null ||
        info.attackBarRect != null ||
        info.defenseBarRect != null ||
        info.staminaBarRect != null
    if (!hasAnyRect) return

    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val aspectRatio = remember(bitmap) { bitmap.width.toFloat() / bitmap.height.toFloat() }
    val shape = RoundedCornerShape(12.dp)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Mapa da leitura", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), shape)
                .heightIn(min = 160.dp)
                .aspectRatio(aspectRatio)
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Debug da leitura do IV",
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.FillBounds
            )
            Canvas(modifier = Modifier.matchParentSize()) {
                drawDebugRect(info.appraisalPanelRect, Color.Magenta)
                drawDebugRect(info.attackBarRect, Color(0xFFFF9800))
                drawDebugRect(info.defenseBarRect, Color(0xFF42A5F5))
                drawDebugRect(info.staminaBarRect, Color(0xFF66BB6A))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DebugLegendChip("Painel", Color.Magenta)
            DebugLegendChip("Atk", Color(0xFFFF9800))
            DebugLegendChip("Def", Color(0xFF42A5F5))
            DebugLegendChip("HP", Color(0xFF66BB6A))
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDebugRect(
    rect: NormalizedDebugRect?,
    color: Color
) {
    if (rect == null) return
    val left = rect.left * size.width
    val top = rect.top * size.height
    val width = (rect.right - rect.left) * size.width
    val height = (rect.bottom - rect.top) * size.height
    if (width <= 0f || height <= 0f) return

    drawRect(
        color = color.copy(alpha = 0.16f),
        topLeft = Offset(left, top),
        size = Size(width, height)
    )
    drawRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(width, height),
        style = Stroke(width = 3f)
    )
}

@Composable
private fun DebugLegendChip(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .border(1.dp, color, RoundedCornerShape(999.dp))
            )
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun PvpHelpPanel(
    leagueRanks: List<PvpLeagueRankInfo>,
    speciesRanks: List<PvpSpeciesRankInfo> = emptyList()
) {
    val context = LocalContext.current
    val orderedLeagues = listOf(PvpLeague.LITTLE, PvpLeague.GREAT, PvpLeague.ULTRA, PvpLeague.MASTER)
    val orderedRanks = orderedLeagues.mapNotNull { league ->
        leagueRanks.firstOrNull { it.league == league }
    }
    val bestBySpecies = speciesRankCardsForLeague(context, speciesRanks, selectedLeague = null)
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Log do ranking PvP", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (orderedRanks.isEmpty()) {
                Text("Nenhum ranking por liga foi calculado para este Pokémon.", style = MaterialTheme.typography.bodySmall)
            } else {
                if (bestBySpecies.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Melhor ranking por espécie", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        bestBySpecies.take(3).forEach { rankCard ->
                            Text("${rankCard.pokemonName}: ${rankCard.value}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                orderedRanks.forEach { info ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(leagueDisplayName(info.league), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        info.pokemonName?.let { pokemonName ->
                            Text("Melhor opção: $pokemonName", style = MaterialTheme.typography.bodySmall)
                        }
                        if (info.eligible) {
                            Text(
                                "Rank ${info.rank ?: "-"} | Melhor CP ${info.bestCp ?: "-"} | Nível ${info.bestLevel?.formatLevelDebug() ?: "-"}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(info.description, style = MaterialTheme.typography.bodySmall)
                        info.stadiumUrl?.let { url ->
                            TextButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            ) {
                                Text("Abrir no Stadium")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VivillonHelpPanel(
    pattern: VivillonPattern?,
    info: com.mewname.app.model.VivillonDebugInfo?,
    bitmap: Bitmap?
) {
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Log do padrão Vivillon", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text("Padrão detectado: ${pattern?.label ?: "Não identificado"}", style = MaterialTheme.typography.bodySmall)
            Text("Melhor referência: ${info?.bestReferenceName ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Distância: ${info?.bestDistance?.formatDebugDouble() ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Segunda referência: ${info?.secondReferenceName ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Distância 2: ${info?.secondDistance?.formatDebugDouble() ?: "-"}", style = MaterialTheme.typography.bodySmall)
            Text("Aceita: ${info?.accepted ?: false}", style = MaterialTheme.typography.bodySmall)
            if (bitmap != null) {
                debugRectSummary("Vivillon", info?.bestCandidateRect, bitmap)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("Refs usadas: unique_pokemon_refs/vivillon", style = MaterialTheme.typography.bodySmall)
            info?.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                Text("Obs: $notes", style = MaterialTheme.typography.bodySmall)
            }
            if (bitmap != null && info != null && info.candidateRects.isNotEmpty()) {
                VivillonDebugOverlay(bitmap = bitmap, info = info)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VivillonDebugOverlay(
    bitmap: Bitmap,
    info: com.mewname.app.model.VivillonDebugInfo
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val aspectRatio = remember(bitmap) { bitmap.width.toFloat() / bitmap.height.toFloat() }
    val shape = RoundedCornerShape(12.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Mapa da leitura", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), shape)
                .heightIn(min = 160.dp)
                .aspectRatio(aspectRatio)
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Debug da leitura do Vivillon",
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.FillBounds
            )
            Canvas(modifier = Modifier.matchParentSize()) {
                info.candidateRects.forEach { rect ->
                    drawDebugRect(rect, Color(0xFFFFC107))
                }
                drawDebugRect(info.bestCandidateRect, Color.Magenta)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DebugLegendChip("Candidatos", Color(0xFFFFC107))
            DebugLegendChip("Melhor área", Color.Magenta)
        }
    }
}

@Composable
private fun SizeHelpPanel(size: PokemonSize, info: com.mewname.app.model.SizeDebugInfo?) {
    AppSectionCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Log do tamanho", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text("Tamanho detectado: ${sizeDisplayName(size)}", style = MaterialTheme.typography.bodySmall)
            if (size == PokemonSize.NORMAL) {
                Text("Normal é usado quando nenhum dos tamanhos especiais está marcado.", style = MaterialTheme.typography.bodySmall)
            }
            if (info != null) {
                if (info.candidateLines.isNotEmpty()) {
                    Text("Linhas: ${info.candidateLines.joinToString(" | ")}", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Visual: ${info.visualSize?.name ?: "-"} ratio=${info.visualBadgeRatio?.let { "%.3f".format(it) } ?: "-"}",
                    style = MaterialTheme.typography.bodySmall
                )
                if (info.notes.isNotBlank()) {
                    Text("Obs: ${info.notes}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}