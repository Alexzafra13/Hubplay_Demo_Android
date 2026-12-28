package com.alex.hubplay.ui.person

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.data.PersonDetail
import com.alex.hubplay.ui.catalog.TitleStage
import com.alex.hubplay.ui.components.CenteredSpinner
import com.alex.hubplay.ui.components.ErrorState
import com.alex.hubplay.ui.components.StageName
import com.alex.hubplay.ui.theme.BgElevated
import com.alex.hubplay.ui.theme.TextSecondary

/** Alguien del reparto o del equipo y sus títulos en la biblioteca. */
@Composable
fun PersonDetailScreen(viewModel: PersonDetailViewModel, onOpenItem: (String, MediaKind) -> Unit) {
    val ui by viewModel.ui.collectAsState()
    val person = ui.person
    val error = ui.error
    when {
        person != null -> TitleStage(person.filmography, stringResource(R.string.person_no_filmography), onOpenItem) {
            PersonMark(person)
        }
        error != null  -> ErrorState(message = error, onRetry = viewModel::load)
        else           -> CenteredSpinner()
    }
}

@Composable
private fun PersonMark(person: PersonDetail) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(BgElevated), contentAlignment = Alignment.Center) {
            if (person.imageUrl != null) {
                AsyncImage(
                    model              = person.imageUrl,
                    contentDescription = null,
                    contentScale       = ContentScale.Crop,
                    modifier           = Modifier.fillMaxSize(),
                )
            } else {
                Text(person.name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = TextSecondary)
            }
        }
        Column {
            StageName(person.name, logoUrl = null)
            val role = when (person.type?.lowercase()) {
                "actor"    -> stringResource(R.string.person_role_actor)
                "director" -> stringResource(R.string.person_role_director)
                "writer"   -> stringResource(R.string.person_role_writer)
                else       -> person.type
            }
            if (!role.isNullOrBlank()) Text(role, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
    }
}
