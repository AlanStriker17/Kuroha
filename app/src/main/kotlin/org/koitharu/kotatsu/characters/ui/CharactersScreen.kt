package org.koitharu.kotatsu.characters.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.koitharu.kotatsu.characters.anilist.AniListCharacter
import org.koitharu.kotatsu.characters.bio.BioSegment
import org.koitharu.kotatsu.characters.bio.BioLanguage
import org.koitharu.kotatsu.characters.bio.BioText
import org.koitharu.kotatsu.characters.bio.BioTextParser
import org.koitharu.kotatsu.characters.bio.CharacterBioLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharactersScreen(
    characters: List<AniListCharacter>,
    onClose: () -> Unit,
    appLanguageTags: List<String> = emptyList(),
) {
    val appLanguage = CharacterBioLanguage.primaryLanguage(appLanguageTags)
    val selected = remember { mutableStateOf<AniListCharacter?>(null) }
    val revealed = remember { mutableStateMapOf<Pair<Int, Int>, Boolean>() }

    Scaffold(
        topBar = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Characters", Modifier.padding(16.dp), fontWeight = FontWeight.Bold)
            }
        },
    ) { padding ->
        if (characters.isEmpty()) {
            Text("No character data", Modifier.padding(16.dp))
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(characters, key = { it.id }) { character ->
                    CharacterCard(character) { selected.value = character }
                }
            }
        }
    }

    selected.value?.let { character ->
        ModalBottomSheet(onDismissRequest = onClose) {
            CharacterDetail(
                character = character,
                bioText = BioTextParser.parse(
                    BioTextParser.resolve(
                        BioLanguage.Setting.MATCH_APP,
                        appLanguage,
                        character.description,
                        null,
                    ),
                ),
                revealed = revealed,
            )
        }
    }
}

@Composable
fun CharactersScreenFromSettings(
    characters: List<AniListCharacter>,
    onClose: () -> Unit,
    settings: org.koitharu.kotatsu.core.prefs.AppSettings,
) {
    CharactersScreen(
        characters = characters,
        onClose = onClose,
        appLanguageTags = CharacterBioLanguage.tags(settings),
    )
}

@Composable
private fun CharacterCard(character: AniListCharacter, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Column(Modifier.padding(8.dp)) {
            AsyncImage(
                model = character.imageUrl,
                contentDescription = character.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(character.name, Modifier.padding(top = 8.dp))
            Text(character.role.orEmpty())
        }
    }
}

@Composable
private fun CharacterDetail(
    character: AniListCharacter,
    bioText: BioText,
    revealed: MutableMap<Pair<Int, Int>, Boolean>,
) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(character.name, style = androidx.compose.ui.text.TextStyle(fontWeight = FontWeight.Bold))
        AssistChip(onClick = {}, label = { Text(character.role.orEmpty()) })
        bioText.segments.forEachIndexed { index, segment ->
            BioSegmentText(segment, key = character.id to index, revealed = revealed)
        }
    }
}

@Composable
private fun BioSegmentText(
    segment: BioSegment,
    key: Pair<Int, Int>,
    revealed: MutableMap<Pair<Int, Int>, Boolean>,
) {
    if (!segment.spoiler) {
        Text(AnnotatedString(segment.text))
        return
    }
    if (revealed[key] == true) {
        Text(AnnotatedString(segment.text))
    } else {
        androidx.compose.material3.TextButton(onClick = { revealed[key] = true }) {
            Text("Tap to reveal spoiler")
        }
    }
}
