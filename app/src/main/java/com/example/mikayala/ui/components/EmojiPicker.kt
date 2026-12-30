package com.example.mikayala.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.OutlinedFlag
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SentimentSatisfiedAlt
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.WavingHand
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class EmojiItem(val char: String, val name: String, val category: String, val keywords: String = "")

data class CategoryTab(val id: String, val icon: ImageVector, val name: String)

/**
 * Catalogue complet (Unicode ≤ 15.0, ~1 870 émojis) avec noms et mots-clés français.
 * Fichier : assets/emoji/emoji_fr.tsv — source emojibase-data (MIT) / CLDR (licence Unicode).
 *
 * Images Apple ajoutées au moment du build, usage privé. Si elles manquent, police Noto.
 */
object EmojiCatalog {
    @Volatile private var cache: List<EmojiItem>? = null

    fun load(context: Context): List<EmojiItem> {
        cache?.let { return it }
        val list = try {
            context.assets.open("emoji/emoji_fr.tsv").bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.filter { it.isNotBlank() && !it.startsWith("#") }.mapNotNull { line ->
                    val p = line.split('\t')
                    if (p.size < 3) null else EmojiItem(
                        char = p[1], name = p[2], category = p[0], keywords = normalize(p[2] + " " + p.getOrElse(3) { "" })
                    )
                }.toList()
            }
        } catch (_: Exception) {
            emptyList()
        }
        cache = list
        return list
    }

    /** Minuscules sans accents : « cœur » trouvé avec « coeur », « fête » avec « fete ». */
    fun normalize(s: String): String {
        val lower = s.lowercase().replace("œ", "oe").replace("æ", "ae").replace("’", "'")
        return java.text.Normalizer.normalize(lower, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
    }

    fun search(all: List<EmojiItem>, query: String): List<EmojiItem> {
        val words = normalize(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return all.filter { e -> words.all { w -> e.keywords.contains(w) } }
    }
}

private const val RECENTS_KEY = "recent_emojis"
private const val RECENTS_MAX = 32

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmojiPicker(
    onEmojiSelected: (String) -> Unit,
    onBackspace: (() -> Unit)? = null,
    onSearchFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE) }

    var allEmojis by remember { mutableStateOf<List<EmojiItem>>(emptyList()) }
    LaunchedEffect(Unit) {
        if (allEmojis.isEmpty()) allEmojis = withContext(Dispatchers.IO) { EmojiCatalog.load(context) }
    }

    var searchQuery by remember { mutableStateOf("") }
    var recentEmojis by remember {
        mutableStateOf(
            prefs.getString(RECENTS_KEY, "")
                ?.split(",")
                // anciennes entrées « mots » (Map, Camping…) écartées : seuls de vrais émojis restent
                ?.filter { it.isNotBlank() && it.none { c -> c.isLetter() && c.code < 128 } } ?: emptyList()
        )
    }
    var selectedCategory by remember { mutableStateOf(if (recentEmojis.isNotEmpty()) "recents" else "smileys") }

    val categories = remember {
        listOf(
            CategoryTab("recents", Icons.Outlined.Schedule, "Récents"),
            CategoryTab("smileys", Icons.Outlined.SentimentSatisfiedAlt, "Émotions"),
            CategoryTab("people", Icons.Outlined.WavingHand, "Personnes"),
            CategoryTab("animals", Icons.Outlined.Pets, "Animaux et nature"),
            CategoryTab("food", Icons.Outlined.Restaurant, "Nourriture"),
            CategoryTab("activities", Icons.Outlined.SportsSoccer, "Activités"),
            CategoryTab("travel", Icons.Outlined.DirectionsCar, "Voyages"),
            CategoryTab("objects", Icons.Outlined.Lightbulb, "Objets"),
            CategoryTab("symbols", Icons.Outlined.FavoriteBorder, "Symboles"),
            CategoryTab("flags", Icons.Outlined.OutlinedFlag, "Drapeaux")
        )
    }

    val displayedEmojis = remember(searchQuery, selectedCategory, recentEmojis, allEmojis) {
        when {
            searchQuery.isNotBlank() -> EmojiCatalog.search(allEmojis, searchQuery)
            selectedCategory == "recents" -> recentEmojis.map { EmojiItem(it, "récent", "recents") }
            else -> allEmojis.filter { it.category == selectedCategory }
        }
    }
    val gridState = rememberLazyGridState()
    LaunchedEffect(selectedCategory, searchQuery) { gridState.scrollToItem(0) }

    val c = MikayalaColors

    Column(
        modifier = modifier
            .background(c.modal)
            .padding(top = 2.dp)
    ) {
        TextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Rechercher (cœur, rire, fête…)", color = c.textMuted, fontSize = 13.sp) },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(18.dp))
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Effacer la recherche", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = c.surfaceSunken,
                unfocusedContainerColor = c.surfaceSunken,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = c.textPrimary,
                unfocusedTextColor = c.textPrimary,
                cursorColor = c.secondary
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp)
                .heightIn(min = 44.dp)
                .onFocusChanged { onSearchFocusChanged(it.isFocused) }
        )

        // Catégories : défilement horizontal, cible tactile de 48 dp
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            items(categories, key = { it.id }) { tab ->
                val isSelected = selectedCategory == tab.id && searchQuery.isEmpty()
                IconButton(
                    onClick = {
                        searchQuery = ""
                        selectedCategory = tab.id
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) c.accentSoft else Color.Transparent)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.name,
                        tint = if (isSelected) c.accent else c.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (onBackspace != null) {
                item(key = "backspace") {
                    IconButton(
                        onClick = onBackspace,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.Backspace,
                            contentDescription = "Effacer",
                            tint = c.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = c.border, thickness = 0.5.dp)

        val title = if (searchQuery.isNotBlank()) "Résultats" else categories.firstOrNull { it.id == selectedCategory }?.name.orEmpty()
        Text(
            title,
            color = c.textSecondary,
            fontSize = 11.sp,
            modifier = Modifier.padding(start = 12.dp, top = 2.dp)
        )

        if (displayedEmojis.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when {
                        allEmojis.isEmpty() && searchQuery.isBlank() && selectedCategory != "recents" -> "Chargement…"
                        selectedCategory == "recents" && searchQuery.isBlank() -> "Aucun émoji récent"
                        else -> "Aucun émoji trouvé"
                    },
                    color = c.textMuted,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                // S'adapte à la largeur : ~8 colonnes sur téléphone, davantage sur tablette
                columns = GridCells.Adaptive(minSize = 44.dp),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(displayedEmojis, key = { it.category + "_" + it.char }) { emoji ->
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onEmojiSelected(emoji.char)
                                val updated = (listOf(emoji.char) + recentEmojis.filter { it != emoji.char }).take(RECENTS_MAX)
                                recentEmojis = updated
                                prefs.edit().putString(RECENTS_KEY, updated.joinToString(",")).apply()
                            }
                            .semantics { contentDescription = emoji.name },
                        contentAlignment = Alignment.Center
                    ) {
                        EmojiGlyph(emoji.char, 26.dp)
                    }
                }
            }
        }
    }
}
