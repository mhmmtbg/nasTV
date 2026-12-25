package com.mhmmtbg.nastv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.mhmmtbg.nastv.R

/** nasTV simgesi: üç diskli NAS kasası ve oynat işareti. */
@Composable
fun LogoMark(width: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.logo_mark), null, modifier.width(width).aspectRatio(53f / 46f))
}

/** "nasTV" yazısı; "nas" temanın yazı rengini alır. */
@Composable
fun Wordmark(height: Dp, modifier: Modifier = Modifier) {
    Box(modifier) {
        Image(painterResource(R.drawable.logo_nas), "nasTV", Modifier.height(height), colorFilter = ColorFilter.tint(pal.label))
        Image(painterResource(R.drawable.logo_tv), null, Modifier.height(height))
    }
}
