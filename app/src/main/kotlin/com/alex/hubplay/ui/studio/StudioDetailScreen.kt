package com.alex.hubplay.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.data.StudioDetail
import com.alex.hubplay.ui.catalog.TitleStage
import com.alex.hubplay.ui.components.CenteredSpinner
import com.alex.hubplay.ui.components.ErrorState
import com.alex.hubplay.ui.components.StageName

/** Un estudio o cadena y lo que hay suyo en la biblioteca. */
@Composable
fun StudioDetailScreen(viewModel: StudioDetailViewModel, onOpenItem: (String, MediaKind) -> Unit) {
    val ui by viewModel.ui.collectAsState()
    val studio = ui.studio
    val error = ui.error
    when {
        studio != null -> TitleStage(studio.items, stringResource(R.string.studio_no_items), onOpenItem) { StudioMark(studio) }
        error != null  -> ErrorState(message = error, onRetry = viewModel::load)
        else           -> CenteredSpinner()
    }
}

/** Placa clara como en la web: los logos de TMDb son para fondo blanco y el negro de Lucasfilm no se veía. */
@Composable
private fun StudioMark(studio: StudioDetail) {
    if (studio.logoUrl.isNullOrBlank()) {
        StageName(studio.name, logoUrl = null)
    } else {
        AsyncImage(
            model              = studio.logoUrl,
            contentDescription = studio.name,
            contentScale       = ContentScale.Fit,
            modifier           = Modifier
                .background(Color.White.copy(alpha = PLATE_ALPHA), RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .heightIn(min = 22.dp, max = 28.dp)
                .widthIn(max = 160.dp),
        )
    }
}

private const val PLATE_ALPHA = 0.92f
