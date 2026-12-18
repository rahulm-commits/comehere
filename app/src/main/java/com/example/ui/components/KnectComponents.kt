package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.PublicProfile
import com.example.ui.theme.*

fun resolvePortraitDrawable(key: String): Int = when (key) {
    "res://portrait_1" -> R.drawable.portrait_1
    "res://portrait_2" -> R.drawable.portrait_2
    "res://portrait_3" -> R.drawable.portrait_3
    "res://portrait_4" -> R.drawable.portrait_4
    "res://portrait_5" -> R.drawable.portrait_5
    "res://portrait_6" -> R.drawable.portrait_6
    else -> R.drawable.portrait_1
}

@Composable
fun KnectPhoto(
    photoUrl: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    fallbackInitial: String = "K"
) {
    when {
        photoUrl.startsWith("res://") -> {
            Image(
                painter = painterResource(id = resolvePortraitDrawable(photoUrl)),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        }
        photoUrl.startsWith("data:image/") -> {
            val bitmap = remember(photoUrl) {
                runCatching {
                    val base64Part = photoUrl.substringAfter("base64,", "")
                    val bytes = Base64.decode(base64Part, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = modifier
                )
            } else {
                InitialFallbackBox(fallbackInitial, modifier)
            }
        }
        photoUrl.startsWith("http://") || photoUrl.startsWith("https://") -> {
            AsyncImage(
                model = photoUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        }
        else -> InitialFallbackBox(fallbackInitial, modifier)
    }
}

@Composable
private fun InitialFallbackBox(initial: String, modifier: Modifier) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(KnectVioletContainer, KnectSurfaceContainerHigh))
        ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial.take(1).uppercase().ifEmpty { "K" },
            style = MaterialTheme.typography.headlineSmall,
            color = KnectOnBackground
        )
    }
}

@Composable
fun KnectAvatar(
    photoUrl: String,
    displayName: String,
    size: Dp = 44.dp,
    isBoosted: Boolean = false,
    isOnline: Boolean = false
) {
    Box(modifier = Modifier.size(size)) {
        val ringModifier = if (isBoosted) {
            Modifier
                .fillMaxSize()
                .border(2.dp, Brush.linearGradient(listOf(KnectViolet, KnectGold)), CircleShape)
                .padding(2.dp)
        } else {
            Modifier.fillMaxSize()
        }
        KnectPhoto(
            photoUrl = photoUrl,
            contentDescription = "$displayName avatar",
            fallbackInitial = displayName,
            modifier = ringModifier.clip(CircleShape)
        )
        if (isOnline) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size * 0.28f).coerceAtLeast(10.dp))
                    .clip(CircleShape)
                    .background(KnectBackground)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(KnectEmeraldBright)
            )
        }
    }
}

@Composable
fun KnectTopBar(
    myProfile: PublicProfile?,
    coins: Int,
    isAdmin: Boolean,
    onOpenSearch: () -> Unit,
    onOpenCoins: () -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenProfile: () -> Unit
) {
    Surface(
        color = KnectBackground,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Brand Mark
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(listOf(KnectViolet, KnectIndigo))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "K",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = KnectOnViolet
                        )
                    }
                    Text(
                        text = "Knect",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = KnectOnBackground
                    )
                }

                // Right Actions (48.dp touch targets guaranteed)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("top_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search people",
                            tint = KnectOnBackground
                        )
                    }

                    Surface(
                        onClick = onOpenCoins,
                        shape = RoundedCornerShape(999.dp),
                        color = KnectSurfaceContainerHigh,
                        border = BorderStroke(1.dp, KnectGold.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("top_coins_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = "Coins",
                                tint = KnectGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = coins.toString(),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.labelLarge,
                                color = KnectGold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (isAdmin) {
                        IconButton(
                            onClick = onOpenAdmin,
                            modifier = Modifier.testTag("top_admin_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AdminPanelSettings,
                                contentDescription = "Admin console",
                                tint = KnectRose
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenProfile)
                            .testTag("top_profile_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        KnectAvatar(
                            photoUrl = myProfile?.photoUrl ?: "res://portrait_1",
                            displayName = myProfile?.displayName ?: "Me",
                            size = 36.dp,
                            isBoosted = myProfile?.isBoosted == true
                        )
                    }
                }
            }
            HorizontalDivider(color = KnectOutlineSubtle, thickness = 1.dp)
        }
    }
}
