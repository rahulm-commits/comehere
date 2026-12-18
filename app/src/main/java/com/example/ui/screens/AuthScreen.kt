package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ModerationBanDoc
import com.example.model.StarterCatalog
import com.example.ui.components.KnectPhoto
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun AuthLandingScreen(
    isSigningIn: Boolean,
    errorMessage: String?,
    onGoogleSignIn: () -> Unit
) {
    val scroll = rememberScrollState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KnectBackground)
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.Center)
                .verticalScroll(scroll)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Top Brand Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(KnectViolet, KnectIndigo))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "K",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = KnectOnViolet
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = KnectOnBackground
                )
            }

            // Live pill
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = KnectVioletContainer,
                border = BorderStroke(1.dp, KnectViolet.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(KnectEmeraldBright)
                    )
                    Text(
                        text = stringResource(R.string.auth_badge_live),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = KnectOnBackground
                    )
                }
            }

            Text(
                text = stringResource(R.string.auth_hero_title),
                style = MaterialTheme.typography.displaySmall,
                color = KnectOnBackground
            )

            Text(
                text = stringResource(R.string.auth_hero_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = KnectOnSurfaceVariant
            )

            // Starter portrait showcase strip (4 cards)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StarterCatalog.STARTER_PROFILES.take(4).forEach { profile ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(0.76f)
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.dp, KnectOutlineSubtle, RoundedCornerShape(18.dp))
                    ) {
                        KnectPhoto(
                            photoUrl = profile.photoUrl,
                            contentDescription = profile.displayName,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            KnectBackground.copy(alpha = 0f),
                                            KnectBackground.copy(alpha = 0.85f)
                                        )
                                    )
                                )
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "${profile.displayName}, ${profile.age}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = KnectOnBackground
                            )
                        }
                    }
                }
            }

            // Highlights Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = KnectSurface,
                border = BorderStroke(1.dp, KnectOutlineSubtle)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FeatureRow(Icons.Filled.AutoAwesome, KnectVioletBright, stringResource(R.string.auth_feature_swipe))
                    FeatureRow(Icons.Filled.Forum, KnectEmerald, stringResource(R.string.auth_feature_chat))
                    FeatureRow(Icons.Filled.SportsEsports, KnectGold, stringResource(R.string.auth_feature_arcade))
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = KnectRoseContainer,
                    border = BorderStroke(1.dp, KnectRose.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = KnectRose,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Button(
                onClick = onGoogleSignIn,
                enabled = !isSigningIn,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KnectOnBackground,
                    contentColor = KnectBackground
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("google_sign_in_button")
            ) {
                if (isSigningIn) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                        color = KnectBackground
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.auth_signing_in),
                        style = MaterialTheme.typography.titleSmall
                    )
                } else {
                    Icon(Icons.Filled.AccountCircle, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.auth_continue_google),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = stringResource(R.string.auth_google_note),
                style = MaterialTheme.typography.bodySmall,
                color = KnectMuted
            )
        }
    }
}

@Composable
private fun FeatureRow(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = KnectOnBackground)
    }
}

@Composable
fun OnboardingScreen(
    initialName: String,
    initialPhotoUrl: String,
    isSaving: Boolean,
    errorMessage: String?,
    onCompressPhoto: suspend (Uri) -> Result<String>,
    onComplete: (
        displayName: String,
        username: String,
        age: Int,
        location: String,
        bio: String,
        socialHandle: String,
        socialPlatform: String,
        photoUrl: String,
        photos: List<String>,
        interests: List<String>,
        isDiscoverable: Boolean
    ) -> Unit,
    onSignOut: () -> Unit
) {
    var displayName by remember { mutableStateOf(initialName.ifBlank { "" }) }
    var username by remember {
        mutableStateOf(
            initialName.lowercase().replace(Regex("[^a-z0-9]"), "_").take(18).ifBlank { "knect_user" }
        )
    }
    var ageText by remember { mutableStateOf("21") }
    var location by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var socialPlatform by remember { mutableStateOf("instagram") }
    var socialHandle by remember { mutableStateOf("") }
    var selectedPhoto by remember {
        mutableStateOf(initialPhotoUrl.ifBlank { StarterCatalog.STARTER_PORTRAIT_KEYS.first() })
    }
    var selectedInterests by remember { mutableStateOf(listOf("Coffee", "Music", "Gaming")) }
    var isDiscoverable by remember { mutableStateOf(true) }
    var photoBusy by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                photoBusy = true
                onCompressPhoto(uri).onSuccess { dataUrl ->
                    selectedPhoto = dataUrl
                }
                photoBusy = false
            }
        }
    }

    val scroll = rememberScrollState()
    Scaffold(
        containerColor = KnectBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .widthIn(max = 560.dp)
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.onboarding_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = KnectOnBackground
                    )
                    Text(
                        text = stringResource(R.string.onboarding_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = KnectOnSurfaceVariant
                    )
                }
                TextButton(onClick = onSignOut) {
                    Text(stringResource(R.string.action_sign_out), color = KnectMuted)
                }
            }

            // Photo preview + Picker
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = KnectSurface,
                border = BorderStroke(1.dp, KnectOutlineSubtle)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        KnectPhoto(
                            photoUrl = selectedPhoto,
                            contentDescription = "Selected avatar",
                            fallbackInitial = displayName,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(20.dp))
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !photoBusy,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = KnectViolet)
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (photoBusy) "Compressing..." else stringResource(R.string.pick_photo))
                            }
                            Text(
                                text = "Or pick a starter avatar below",
                                style = MaterialTheme.typography.bodySmall,
                                color = KnectOnSurfaceVariant
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(StarterCatalog.STARTER_PORTRAIT_KEYS) { key ->
                            val isSelected = selectedPhoto == key
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) KnectVioletBright else KnectOutlineSubtle,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { selectedPhoto = key }
                            ) {
                                KnectPhoto(
                                    photoUrl = key,
                                    contentDescription = "Avatar option",
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it.take(60) },
                label = { Text(stringResource(R.string.field_display_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("onboarding_name_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.take(32) },
                    label = { Text(stringResource(R.string.field_username)) },
                    prefix = { Text("@") },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f).testTag("onboarding_username_input")
                )
                OutlinedTextField(
                    value = ageText,
                    onValueChange = { ageText = it.filter { ch -> ch.isDigit() }.take(2) },
                    label = { Text(stringResource(R.string.field_age)) },
                    singleLine = true,
                    modifier = Modifier.weight(0.7f)
                )
            }

            OutlinedTextField(
                value = location,
                onValueChange = { location = it.take(80) },
                label = { Text(stringResource(R.string.field_location)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(300) },
                label = { Text(stringResource(R.string.field_bio)) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            // Interests
            Text(
                text = stringResource(R.string.field_interests),
                style = MaterialTheme.typography.labelLarge,
                color = KnectOnBackground
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(StarterCatalog.INTEREST_SUGGESTIONS) { tag ->
                    val chosen = tag in selectedInterests
                    FilterChip(
                        selected = chosen,
                        onClick = {
                            selectedInterests = if (chosen) {
                                selectedInterests - tag
                            } else if (selectedInterests.size < 8) {
                                selectedInterests + tag
                            } else selectedInterests
                        },
                        label = { Text(tag) }
                    )
                }
            }

            // Social Handle
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("instagram" to "Instagram", "snapchat" to "Snapchat", "none" to "Hidden").forEach { (id, label) ->
                    FilterChip(
                        selected = socialPlatform == id,
                        onClick = { socialPlatform = id },
                        label = { Text(label) }
                    )
                }
            }
            if (socialPlatform != "none") {
                OutlinedTextField(
                    value = socialHandle,
                    onValueChange = { socialHandle = it.take(50) },
                    label = { Text(stringResource(R.string.field_social_handle)) },
                    prefix = { Text("@") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.field_discoverable), color = KnectOnBackground)
                Switch(checked = isDiscoverable, onCheckedChange = { isDiscoverable = it })
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, color = KnectRose, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    val age = (ageText.toIntOrNull() ?: 21).coerceIn(18, 99)
                    onComplete(
                        displayName,
                        username,
                        age,
                        location,
                        bio,
                        socialHandle,
                        socialPlatform,
                        selectedPhoto,
                        listOf(selectedPhoto),
                        selectedInterests,
                        isDiscoverable
                    )
                },
                enabled = !isSaving && displayName.isNotBlank(),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .testTag("onboarding_submit_button")
            ) {
                Text(
                    text = if (isSaving) stringResource(R.string.onboarding_saving) else stringResource(R.string.onboarding_finish),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun BannedScreen(ban: ModerationBanDoc, onSignOut: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KnectBackground)
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = KnectSurface,
            border = BorderStroke(1.dp, KnectRose.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(KnectRoseContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.GppBad, contentDescription = null, tint = KnectRose, modifier = Modifier.size(34.dp))
                }
                Text(
                    text = stringResource(R.string.banned_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = KnectOnBackground
                )
                Text(
                    text = ban.reason.ifBlank { stringResource(R.string.banned_subtitle) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = KnectOnSurfaceVariant
                )
                Button(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KnectSurfaceContainerHighest)
                ) {
                    Text(stringResource(R.string.action_sign_out), color = KnectOnBackground)
                }
            }
        }
    }
}
