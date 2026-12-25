package com.mhmmtbg.nastv.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import java.util.Locale

val R6 = RoundedCornerShape(6.dp)
val R10 = RoundedCornerShape(10.dp)
val R12 = RoundedCornerShape(12.dp)
val R16 = RoundedCornerShape(16.dp)

/** TV'de mi çalışıyoruz (uzaktan kumanda ile odak gezinmesi). */
val LocalIsTv = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Geniş ekran (tablet, VR paneli): yan menü ve ortalanmış içerik kullanılır. */
val LocalWide = androidx.compose.runtime.staticCompositionLocalOf { false }

/** VR gözlüğü (Meta Quest, Android XR, Pico) içinde panel olarak mı çalışıyoruz. */
val LocalIsVr = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Geniş ekranda okunabilir içerik genişliği için yan boşluk. */
@Composable
fun sideGutter(maxContent: Dp = 880.dp): Dp {
    if (!LocalWide.current) return 0.dp
    val w = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    return ((w - maxContent) / 2).coerceAtLeast(12.dp)
}

/**
 * Tıklamada dalga efekti olmadan (sade) tıklanabilirlik.
 * TV'de odaklanınca vurgu renginde ince bir çerçeve çizilir (gölge/parıltı yok).
 */
@Composable
fun Modifier.tap(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val tv = LocalIsTv.current
    if (!tv) {
        // Fare / VR kumanda ışını ile üzerine gelince hafif bir zemin tonu
        val hovered by src.collectIsHoveredAsState()
        return this
            .hoverable(src, enabled)
            .background(if (hovered && enabled) pal.label.copy(alpha = 0.07f) else Color.Transparent, R10)
            .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
    }
    var focused by remember { mutableStateOf(false) }
    val accent = pal.accent
    return this
        .onFocusChanged { focused = it.isFocused }
        .background(if (focused) pal.label.copy(alpha = 0.08f) else Color.Transparent, R10)
        .border(if (focused) 2.5.dp else 0.dp, if (focused) accent else Color.Transparent, R10)
        .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun Txt(
    text: String,
    style: TextStyle = Type.body,
    color: Color = pal.label,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
    weight: FontWeight? = null,
    onOverflow: ((Boolean) -> Unit)? = null,
) {
    Text(
        text, modifier = modifier, style = style, color = color, maxLines = maxLines,
        overflow = TextOverflow.Ellipsis, textAlign = align, fontWeight = weight,
        onTextLayout = onOverflow?.let { cb -> { r -> cb(r.hasVisualOverflow) } },
    )
}

@Composable
fun Glyph(icon: ImageVector, tint: Color = pal.label, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Icon(icon, contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/** Görsel + yazılı yedek. Görsel yoksa baş harflerle sade bir kutu. */
@Composable
fun Artwork(url: String?, fallback: String, modifier: Modifier = Modifier, shape: RoundedCornerShape = R10) {
    val p = pal
    Box(modifier.clip(shape).background(p.fill), contentAlignment = Alignment.Center) {
        Txt(
            fallback, style = Type.footnote.copy(fontFamily = Serif), color = p.label2,
            align = TextAlign.Center, maxLines = 4, modifier = Modifier.padding(10.dp),
        )
        if (url != null) {
            AsyncImage(url, contentDescription = fallback, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    val p = pal
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(Color(0x55000000))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height).background(p.accent))
    }
}

@Composable
fun WatchedDot(modifier: Modifier = Modifier) {
    val p = pal
    Box(modifier.size(20.dp).background(p.accent, CircleShape), contentAlignment = Alignment.Center) {
        Glyph(Ico.Check, tint = p.onAccent, size = 13.dp)
    }
}

@Composable
fun PosterTile(
    title: String,
    subtitle: String?,
    url: String?,
    progress: Float?,
    watched: Boolean,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    onClick: () -> Unit,
) {
    val m = if (width != null) modifier.width(width) else modifier
    Column(m.tap(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            Artwork(url, title, Modifier.fillMaxSize())
            if (watched) WatchedDot(Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (progress != null && progress > 0f) {
                ProgressBar(progress, Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 8.dp))
            }
        }
        Spacer(Modifier.height(7.dp))
        Txt(title, Type.subhead, maxLines = 1, weight = FontWeight.Medium)
        if (subtitle != null) Txt(subtitle, Type.caption, pal.label2, maxLines = 1)
    }
}

@Composable
fun WideTile(
    title: String,
    subtitle: String?,
    url: String?,
    progress: Float?,
    width: Dp = 260.dp,
    onClick: () -> Unit,
) {
    Column(Modifier.width(width).tap(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            Artwork(url, title, Modifier.fillMaxSize(), R12)
            if (progress != null) {
                ProgressBar(progress, Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp, vertical = 10.dp))
            }
        }
        Spacer(Modifier.height(7.dp))
        Txt(title, Type.subhead, maxLines = 1, weight = FontWeight.Medium)
        if (subtitle != null) Txt(subtitle, Type.caption, pal.label2, maxLines = 1)
    }
}

@Composable
fun LargeTitle(title: String, subtitle: String? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(title, Type.largeTitle)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Txt(subtitle, Type.subhead, pal.label2)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

@Composable
fun RoundIconButton(
    icon: ImageVector, modifier: Modifier = Modifier, tint: Color = pal.label, bg: Color = pal.fill, size: Dp = 40.dp, label: String? = null, onClick: () -> Unit,
) {
    Box(
        modifier.size(size).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier).clip(CircleShape).background(bg).tap(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Glyph(icon, tint, size * 0.5f) }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(title, Type.title2, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Row(Modifier.tap(onClick = onAction), verticalAlignment = Alignment.CenterVertically) {
                Txt(action, Type.subhead, pal.accent)
                Glyph(Ico.Chevron, pal.accent, 14.dp)
            }
        }
    }
}

@Composable
fun Shelf(title: String, action: String? = null, onAction: (() -> Unit)? = null, content: LazyListScope.() -> Unit) {
    Column {
        SectionHeader(title, action, onAction)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** Dolgulu hap düğme (birincil ya da ikincil). */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val p = pal
    val bg = when {
        !enabled -> p.fill
        primary -> p.accent
        else -> p.fill
    }
    val fg = when {
        !enabled -> p.label3
        primary -> p.onAccent
        else -> p.label
    }
    Row(
        modifier.defaultMinSize(minHeight = 46.dp).clip(R12).background(bg).tap(enabled, onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, fg, 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Txt(text, Type.headline, fg, maxLines = 1)
    }
}

/** Eşit genişlikte ikincil eylem kutusu: simge + ad. */
@Composable
fun ActionTile(icon: ImageVector, label: String, active: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = pal
    Column(
        modifier.clip(R12).background(p.group).tap(onClick = onClick).padding(horizontal = 6.dp, vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Glyph(icon, if (active) p.accent else p.label, 22.dp)
        Spacer(Modifier.height(6.dp))
        Txt(label, Type.caption, if (active) p.label else p.label2, maxLines = 1)
    }
}

/** Segment denetimi (iOS UISegmentedControl). */
@Composable
fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val p = pal
    Row(modifier.clip(R10).background(p.fill).padding(3.dp)) {
        options.forEachIndexed { i, o ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .background(if (sel) (if (p.dark) p.fill2 else p.group) else Color.Transparent)
                    .tap { onSelect(i) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) { Txt(o, Type.footnote, if (sel) p.label else p.label2, maxLines = 1, weight = if (sel) FontWeight.SemiBold else FontWeight.Normal) }
        }
    }
}

/** Kaydırılabilir hap seçenekler (sezonlar, türler). */
@Composable
fun ChipRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val p = pal
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options.size) { i ->
            val sel = i == selected
            Box(
                Modifier.clip(CircleShape).background(if (sel) p.label else p.fill).tap { onSelect(i) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) { Txt(options[i], Type.footnote, if (sel) p.bg else p.label, maxLines = 1, weight = FontWeight.Medium) }
        }
    }
}

/** iOS tarzı anahtar. */
@Composable
fun IosSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)? = null) {
    val p = pal
    val track by animateColorAsState(if (checked) p.accent else p.fill2, label = "track")
    val x by animateDpAsState(if (checked) 22.dp else 2.dp, label = "thumb")
    Box(
        Modifier.width(51.dp).height(31.dp).clip(CircleShape).background(track)
            .then(if (onChange != null) Modifier.tap { onChange(!checked) } else Modifier),
    ) {
        Box(Modifier.offset(x = x, y = 2.dp).size(27.dp).clip(CircleShape).background(Color.White))
    }
}

// ---------- Gruplanmış liste (iOS Ayarlar) ----------

@Composable
fun Group(header: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = pal
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (header != null) {
            Txt(header.uppercase(Locale.forLanguageTag("tr")), Type.footnote, p.label2, modifier = Modifier.padding(start = 16.dp, bottom = 7.dp))
        }
        Column(Modifier.fillMaxWidth().clip(R12).background(p.group), content = content)
        if (footer != null) {
            Txt(footer, Type.footnote, p.label2, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
        }
    }
}

@Composable
fun RowDivider(inset: Dp = 16.dp) {
    Box(Modifier.fillMaxWidth().padding(start = inset).height(0.6.dp).background(pal.separator))
}

@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    value: String? = null,
    subtitle: String? = null,
    titleColor: Color? = null,
    chevron: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    checked: Boolean? = null,
    onChecked: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val p = pal
    // Anahtarlı satırda satırın tamamı dokunulabilir/odaklanabilir
    val click = onClick ?: if (checked != null && onChecked != null) ({ onChecked(!checked) }) else null
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .then(if (click != null) Modifier.tap(onClick = click) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, iconTint ?: p.accent, 22.dp)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Txt(title, Type.body, titleColor ?: p.label, maxLines = 2)
            if (subtitle != null) Txt(subtitle, Type.footnote, p.label2, maxLines = 3)
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Txt(value, Type.body, p.label2, maxLines = 1)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        if (checked != null) {
            Spacer(Modifier.width(10.dp))
            IosSwitch(checked)
        }
        if (chevron) {
            Spacer(Modifier.width(6.dp))
            Glyph(Ico.Chevron, p.label3, 15.dp)
        }
    }
}

@Composable
fun FieldRow(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String = "",
    password: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    val p = pal
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(label, Type.body, modifier = Modifier.width(120.dp), maxLines = 1)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Txt(placeholder, Type.body, p.label3, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = Type.body.copy(color = p.label),
                cursorBrush = SolidColor(p.accent),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
        }
    }
}

/** Arama kutusu (iOS UISearchBar). */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val p = pal
    Row(
        modifier.fillMaxWidth().clip(R10).background(p.fill).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(Ico.Search, p.label2, 18.dp)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Txt(placeholder, Type.body, p.label3, maxLines = 1)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = Type.body.copy(color = p.label), cursorBrush = SolidColor(p.accent),
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            )
        }
        if (value.isNotEmpty()) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(p.label3).tap { onChange("") }, contentAlignment = Alignment.Center) {
                Glyph(Ico.Close, p.fill, 12.dp)
            }
        }
    }
}

/** Sade, kenarları yuvarlak pencere (gölgesiz). */
@Composable
fun Sheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val translucent = LocalTranslucentSheets.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
      if (translucent) {
        val v = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect { (v.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(0.15f) }
      }
      CompositionLocalProvider(LocalPalette provides if (translucent) DarkPalette else LocalPalette.current) {
        val p = pal
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(R16)
                .background(if (translucent) androidx.compose.ui.graphics.Color(0xD9141210) else p.group).padding(bottom = 8.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(title, Type.title3, modifier = Modifier.weight(1f))
                RoundIconButton(Ico.Close, size = 30.dp, tint = p.label2, onClick = onDismiss)
            }
            content()
        }
      }
    }
}

/** Oynatıcı içinde açılan pencereler yarı saydam ve koyu olur. */
val LocalTranslucentSheets = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun EmptyState(title: String, text: String, icon: ImageVector? = null, action: String? = null, onAction: () -> Unit = {}) {
    val p = pal
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Glyph(icon, p.label3, 44.dp)
            Spacer(Modifier.height(14.dp))
        }
        Txt(title, Type.title2, align = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Txt(text, Type.callout, p.label2, align = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            Pill(action, onClick = onAction)
        }
    }
}

@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 20.dp) {
    androidx.compose.material3.CircularProgressIndicator(modifier.size(size), color = pal.label2, strokeWidth = 2.dp)
}

@Composable
fun BoxScope.TopBackButton(onBack: () -> Unit) {
    RoundIconButton(
        Ico.Back, Modifier.statusBarsPadding().padding(12.dp).align(Alignment.TopStart),
        tint = Color.White, bg = Color(0x99000000), label = "Geri", onClick = onBack,
    )
}

fun fmtTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}

fun fmtRemaining(ms: Long): String {
    val min = (ms / 60000).coerceAtLeast(1)
    return if (min >= 60) "${min / 60} sa ${min % 60} dk kaldı" else "$min dk kaldı"
}

fun fmtRuntime(min: Int?): String? {
    if (min == null || min <= 0) return null
    val h = min / 60
    val m = min % 60
    return if (h > 0) "$h sa $m dk" else "$m dk"
}

fun fmtSize(bytes: Long): String {
    if (bytes <= 0) return "-"
    val gb = bytes / 1024.0 / 1024.0 / 1024.0
    return if (gb >= 1) String.format(Locale.ROOT, "%.2f GB", gb) else String.format(Locale.ROOT, "%.0f MB", bytes / 1024.0 / 1024.0)
}

fun fmtRating(r: Double?): String? = r?.let { String.format(Locale.ROOT, "%.1f", it) }

fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Üst kabın yatay iç boşluğunu taşarak tam genişliğe yayılır. */
fun Modifier.layoutBleed(h: Dp): Modifier = this.layout { measurable, constraints ->
    val px = h.roundToPx()
    val w = constraints.maxWidth + px * 2
    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-px, 0) }
}
