package com.leanwell.echo.ui.components

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.InterFontFamily
import com.leanwell.echo.ui.util.rememberEchoLayoutMetrics

private val ProfileSheetBg = Color(0xFF1B1A1F)
private val ProfileCardBg = Color(0xFF2C2B30)
private val ProfileAccentRed = Color(0xFFF7313E)
private val ProfileDivider = Color(0xFFFFFFFF).copy(alpha = 0.08f)

val EchoAvatarGradients = listOf(
    listOf(Color(0xFFD9D9D9), Color(0xFFB5B5BD)),
    listOf(Color(0xFFFB2C48), Color(0xFF8C1D40)),
    listOf(Color(0xFF7B5CFA), Color(0xFF432371)),
    listOf(Color(0xFF00C6FF), Color(0xFF0072FF)),
    listOf(Color(0xFF1DB954), Color(0xFF0F6B30)),
    listOf(Color(0xFFFFA726), Color(0xFFEF5350)),
    listOf(Color(0xFFFF6B9D), Color(0xFFC06C84)),
    listOf(Color(0xFF00E5FF), Color(0xFF0097A7)),
    listOf(Color(0xFFFFEA00), Color(0xFFFF9100)),
    listOf(Color(0xFFB388FF), Color(0xFF536DFE)),
    listOf(Color(0xFF69F0AE), Color(0xFF00BFA5)),
    listOf(Color(0xFF3A3A3F), Color(0xFF141418)),
)

private fun firstGrapheme(text: String): String {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return "E"
    val it = java.text.BreakIterator.getCharacterInstance()
    it.setText(trimmed)
    val start = it.first()
    val end = it.next()
    val first = if (end != java.text.BreakIterator.DONE) trimmed.substring(start, end) else trimmed.take(1)
    return if (first.length == 1 && first[0].isLetter()) first.uppercase() else first
}

private fun takeCodePoints(text: String, maxCodePoints: Int): String {
    if (text.codePointCount(0, text.length) <= maxCodePoints) return text
    return text.substring(0, text.offsetByCodePoints(0, maxCodePoints))
}

@Composable
fun ProfileAvatarCircle(
    displayName: String,
    colorIndex: Int,
    sizeDp: Int = 34,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    avatarUri: String? = null,
    avatarEmoji: String? = null,
) {
    val palette = EchoAvatarGradients.getOrElse(colorIndex) { EchoAvatarGradients[0] }
    val initial = remember(displayName, avatarEmoji) {
        avatarEmoji?.takeIf { it.isNotBlank() }?.let(::firstGrapheme) ?: firstGrapheme(displayName)
    }
    val photoBitmap = remember(avatarUri) {
        val rawPath = avatarUri?.substringBefore('?')
        if (!rawPath.isNullOrBlank()) {
            val f = java.io.File(rawPath)
            if (f.exists() && f.length() > 0L) BitmapFactory.decodeFile(f.absolutePath) else null
        } else {
            null
        }
    }
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(palette))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (photoBitmap != null) {
            Image(
                bitmap = photoBitmap.asImageBitmap(),
                contentDescription = displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = initial,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (sizeDp * 0.44f).sp,
                color = if (colorIndex == 0) Color(0xFF1B1A1F) else Color.White,
            )
        }
    }
}

@Composable
fun ProfileCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(EchoColors.White.copy(alpha = 0.06f))
            .border(0.75.dp, EchoColors.White.copy(alpha = 0.25f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_figma_close),
            contentDescription = "Close",
            tint = EchoColors.White,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Profile bottom sheet matching Figma `12-26-26-ui -> profile page` (`39:3650`).
 */
@Composable
fun ProfileSheet(
    displayName: String,
    avatarColorIndex: Int,
    onSaveProfile: (String, Int) -> Unit,
    onOpenStats: () -> Unit,
    onEchoWrappedClick: () -> Unit,
    onDismiss: () -> Unit,
    avatarUri: String? = null,
    onSaveAvatarUri: (String?) -> Unit = {},
    avatarEmoji: String? = null,
    onSaveAvatarEmoji: (String?) -> Unit = {},
) {
    val context = LocalContext.current
    val metrics = rememberEchoLayoutMetrics()
    var editing by remember { mutableStateOf(false) }
    var draftName by remember(displayName) { mutableStateOf(displayName) }
    var draftColor by remember(avatarColorIndex) { mutableIntStateOf(avatarColorIndex) }
    var draftEmoji by remember(avatarEmoji) { mutableStateOf(avatarEmoji.orEmpty()) }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) pendingCropUri = uri
    }

    if (pendingCropUri != null) {
        ProfileCropDialog(
            sourceUri = pendingCropUri!!,
            onCropped = { savedPath ->
                onSaveAvatarUri(savedPath)
                pendingCropUri = null
            },
            onDismiss = { pendingCropUri = null },
        )
        return
    }

    EchoDraggableBottomSheet(
        onDismiss = onDismiss,
        backgroundColor = ProfileSheetBg,
    ) {
            // Header: echo logo + "Profile" + circular X close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_echo_logo),
                    contentDescription = "Echo",
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(EchoColors.White),
                    modifier = Modifier
                        .width(86.dp)
                        .height(16.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Profile",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    color = EchoColors.White,
                    modifier = Modifier.weight(1f),
                )
                ProfileCloseButton(onClick = onDismiss)
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Card 1: Profile Info
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(ProfileCardBg)
                    .clickable { editing = !editing }
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProfileAvatarCircle(
                        displayName = if (editing) draftName else displayName,
                        colorIndex = if (editing) draftColor else avatarColorIndex,
                        avatarUri = avatarUri,
                        avatarEmoji = if (editing) draftEmoji.takeIf { it.isNotBlank() } else avatarEmoji,
                        sizeDp = 52,
                        onClick = { editing = !editing },
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            color = EchoColors.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (editing) "Tap Save to update profile" else "Profile info",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.sp,
                            color = EchoColors.White.copy(alpha = 0.72f),
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = EchoColors.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(16.dp),
                    )
                }

                if (editing) {
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = takeCodePoints(it, 36) },
                        label = { Text("Display Name", color = EchoColors.TextSecondary) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = EchoColors.White,
                            unfocusedTextColor = EchoColors.White,
                            focusedBorderColor = ProfileAccentRed,
                            unfocusedBorderColor = EchoColors.White.copy(alpha = 0.2f),
                            cursorColor = ProfileAccentRed,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable { imagePicker.launch("image/*") }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "Import Photo",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = EchoColors.White,
                            )
                        }
                        if (!avatarUri.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .clickable { onSaveAvatarUri(null) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = "Remove",
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = ProfileAccentRed,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Emoji Icon",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = EchoColors.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val presetEmojis = remember { listOf("🎵", "🎧", "🔥", "✨", "🌙", "🎸", "🎹", "💿") }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        presetEmojis.forEach { em ->
                            val active = draftEmoji == em
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (active) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                                    .border(
                                        width = if (active) 1.dp else 0.dp,
                                        color = if (active) ProfileAccentRed else Color.Transparent,
                                        shape = CircleShape,
                                    )
                                    .clickable {
                                        draftEmoji = em
                                        onSaveAvatarEmoji(em)
                                        onSaveAvatarUri(null)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = em, fontSize = 15.sp)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = draftEmoji,
                            onValueChange = { input ->
                                val one = if (input.isBlank()) "" else firstGrapheme(input)
                                draftEmoji = one
                            },
                            label = { Text("Custom Emoji", color = EchoColors.TextSecondary, fontSize = 12.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = EchoColors.White,
                                unfocusedTextColor = EchoColors.White,
                                focusedBorderColor = ProfileAccentRed,
                                unfocusedBorderColor = EchoColors.White.copy(alpha = 0.2f),
                                cursorColor = ProfileAccentRed,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        if (draftEmoji.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable {
                                        draftEmoji = ""
                                        onSaveAvatarEmoji(null)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = "Clear",
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.sp,
                                    color = ProfileAccentRed,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        EchoAvatarGradients.chunked(6).forEachIndexed { rowIdx, rowColors ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                rowColors.forEachIndexed { colIdx, colors ->
                                    val idx = rowIdx * 6 + colIdx
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(colors))
                                            .border(
                                                width = if (draftColor == idx) 2.5.dp else 0.dp,
                                                color = if (draftColor == idx) EchoColors.White else Color.Transparent,
                                                shape = CircleShape,
                                            )
                                            .clickable { draftColor = idx },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(ProfileAccentRed)
                                .clickable {
                                    onSaveProfile(draftName.trim().ifBlank { "Echo Listener" }, draftColor)
                                    val cleanEmoji = draftEmoji.trim().takeIf { it.isNotEmpty() }
                                    onSaveAvatarEmoji(cleanEmoji)
                                    if (cleanEmoji != null) onSaveAvatarUri(null)
                                    editing = false
                                }
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = "Save",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = EchoColors.White,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Card 2: Echo Wrapped ("Coming Soon!") & Listening Statistics
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(ProfileCardBg),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onEchoWrappedClick)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Echo Wrapped",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 16.sp,
                        color = Color(0xFFEFEFEF),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = EchoColors.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(16.dp),
                    )
                }
                HorizontalDivider(
                    color = ProfileDivider,
                    thickness = 0.75.dp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenStats)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Listening Statistics",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 16.sp,
                        color = Color(0xFFEFEFEF),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = EchoColors.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Card 3: Recommend Echo & Visit Github Repository
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(ProfileCardBg),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Check out Echo — a fast, liquid-glass music player for Android! https://github.com/leanwell/echo-android",
                                )
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(send, "Recommend Echo"))
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_figma_share_alt),
                        contentDescription = null,
                        tint = ProfileAccentRed,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Recommend Echo",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        color = ProfileAccentRed,
                    )
                }
                HorizontalDivider(
                    color = ProfileDivider,
                    thickness = 0.75.dp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/leanwell/echo-android")),
                                )
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_figma_github),
                        contentDescription = null,
                        tint = ProfileAccentRed,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Visit Github Repository",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        color = ProfileAccentRed,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
    }
}
