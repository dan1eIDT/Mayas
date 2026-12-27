/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.feature.chats.ChatListScreen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dan1eidtj.chats.R
import com.dan1eidtj.mayas.core.ui.theme.MayasTheme
import com.dan1eidtj.mayas.core_ui.ui.components.UserAvatarView
import com.dan1eidtj.mayas.feature.StoriesRow
import com.dan1eidtj.mayas.feature.StoryGroup
import com.dan1eidtj.mayas.feature.StoryOwner
import kotlin.math.roundToInt

data class FolderChipItem(
    val key: String,
    val label: String,
    val count: Int,
    val selected: Boolean,
    val onClick: () -> Unit
)

@Stable
class MayasHeaderState(private val rangePx: Float) {
    var offset by mutableFloatStateOf(0f)
        private set
    var enabled by mutableStateOf(true)

    val progress: Float
        get() = if (rangePx <= 0f) 0f else (offset / rangePx).coerceIn(0f, 1f)

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (!enabled || available.y >= 0f) return Offset.Zero
            val newOffset = (offset - available.y).coerceIn(0f, rangePx)
            val used = newOffset - offset
            offset = newOffset
            return Offset(0f, -used)
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            if (!enabled || available.y <= 0f) return Offset.Zero
            val newOffset = (offset - available.y).coerceIn(0f, rangePx)
            val used = offset - newOffset
            offset = newOffset
            return Offset(0f, used)
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            settle()
            return Velocity.Zero
        }
    }

    suspend fun settle() {
        if (offset <= 0f || offset >= rangePx) return
        val target = if (offset > rangePx / 2f) rangePx else 0f
        animate(offset, target, animationSpec = tween(180)) { value, _ -> offset = value }
    }

    suspend fun expand() {
        if (offset <= 0f) return
        animate(offset, 0f, animationSpec = tween(180)) { value, _ -> offset = value }
    }
}

@Composable
fun rememberMayasHeaderState(range: Dp = 120.dp): MayasHeaderState {
    val rangePx = with(LocalDensity.current) { range.toPx() }
    return remember(rangePx) { MayasHeaderState(rangePx) }
}

internal fun Map<String, Any>.matchesFolder(folder: ChatFolder): Boolean {
    val isGroup = this["isGroup"] as? Boolean ?: false
    return when (folder) {
        ChatFolder.ALL -> true
        ChatFolder.PINNED -> this["isPinned"] as? Boolean ?: false
        ChatFolder.GROUPS -> isGroup && this["chatType"] != "CHANNEL" &&
                !(this["isSavedMessages"] as? Boolean ?: false)
        ChatFolder.CHANNELS -> this["chatType"] == "CHANNEL"
        ChatFolder.CONTACTS -> !isGroup
    }
}

private fun Modifier.collapseVertically(progress: () -> Float, fadeEnd: Float): Modifier =
    this
        .layout { measurable, constraints ->
            val placeable = measurable.measure(
                constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
            )
            val p = progress()
            val height = (placeable.height * (1f - p)).roundToInt()
            layout(placeable.width, height) {
                placeable.placeWithLayer(0, 0) {
                    alpha = (1f - p / fadeEnd).coerceIn(0f, 1f)
                }
            }
        }
        .clipToBounds()

private fun Modifier.revealHorizontally(progress: () -> Float): Modifier =
    this
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val p = progress()
            val width = (placeable.width * p).roundToInt()
            layout(width, placeable.height) {
                placeable.placeWithLayer(0, 0) { alpha = p }
            }
        }
        .clipToBounds()

@Composable
fun HeaderSection(
    progress: () -> Float,
    statusLabel: (() -> String)?,
    statusColor: Color,
    statusSpinner: Boolean,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onAddFriendClick: () -> Unit,
    onMenuClick: () -> Unit,
    onGlobalSearchClick: () -> Unit,
    showSearchField: Boolean,
    showAddFriendButton: Boolean,
    showStories: Boolean,
    stories: List<StoryGroup>,
    myOwner: StoryOwner,
    seen: Set<String>,
    onStoryAdd: () -> Unit,
    onStoryOpen: (Int) -> Unit,
    folderChips: List<FolderChipItem>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 6.dp)
    ) {
        HeaderTitleBar(
            progress = progress,
            statusLabel = statusLabel,
            statusColor = statusColor,
            statusSpinner = statusSpinner,
            avatarOwner = stories.firstOrNull()?.owner ?: myOwner,
            hasStories = stories.isNotEmpty(),
            showAddFriendButton = showAddFriendButton,
            onAvatarClick = {
                if (stories.isNotEmpty()) onStoryOpen(0) else onStoryAdd()
            },
            onGlobalSearchClick = onGlobalSearchClick,
            onAddFriendClick = onAddFriendClick,
            onMenuClick = onMenuClick
        )

        if (showStories) {
            Box(modifier = Modifier.collapseVertically(progress, 0.6f)) {
                StoriesRow(
                    ordered = stories,
                    myOwner = myOwner,
                    seen = seen,
                    onAdd = onStoryAdd,
                    onOpen = onStoryOpen
                )
            }
        }

        if (showSearchField) {
            Box(modifier = Modifier.collapseVertically(progress, 0.85f)) {
                HeaderSearchPill(query = searchQuery, onQueryChange = onSearchChange)
            }
        }

        FolderChipsRow(chips = folderChips)
    }
}

@Composable
private fun HeaderTitleBar(
    progress: () -> Float,
    statusLabel: (() -> String)?,
    statusColor: Color,
    statusSpinner: Boolean,
    avatarOwner: StoryOwner,
    hasStories: Boolean,
    showAddFriendButton: Boolean,
    onAvatarClick: () -> Unit,
    onGlobalSearchClick: () -> Unit,
    onAddFriendClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val density = LocalDensity.current
    val avatarShift = with(density) { 42.dp.toPx() }
    val brandText = stringResource(R.string.brand_lowercase_mark)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 16.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(34.dp)
                .graphicsLayer {
                    val p = ((progress() - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    alpha = p
                    scaleX = 0.6f + 0.4f * p
                    scaleY = 0.6f + 0.4f * p
                }
                .clip(CircleShape)
                .then(
                    if (hasStories) Modifier.border(2.dp, MayasTheme.Accent, CircleShape)
                    else Modifier
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { if (progress() > 0.5f) onAvatarClick() }
                .padding(3.dp),
            contentAlignment = Alignment.Center
        ) {
            UserAvatarView(
                avatarUrl = avatarOwner.avatarUrl,
                useCustomAvatar = avatarOwner.useCustomAvatar,
                profileIcon = avatarOwner.profileIcon,
                profileGlow = avatarOwner.profileGlow,
                isPremium = avatarOwner.isPremium,
                frameType = avatarOwner.avatarFrame,
                size = 28.dp
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((avatarShift * progress()).roundToInt(), 0) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedContent(
                targetState = statusLabel != null,
                transitionSpec = {
                    (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(220)))
                        .togetherWith(slideOutVertically(tween(220)) { -it / 2 } + fadeOut(tween(140)))
                        .using(SizeTransform(clip = true))
                },
                label = "headerTitle"
            ) { hasStatus ->
                if (hasStatus) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (statusSpinner) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = statusColor
                            )
                        }
                        ConnectionLabel(
                            label = statusLabel ?: EmptyStatusLabel,
                            color = statusColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    Text(
                        text = brandText,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = MayasTheme.TextPrimary,
                        letterSpacing = (-0.5).sp
                    )
                }
            }
        }

        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onGlobalSearchClick,
                modifier = Modifier
                    .revealHorizontally(progress)
                    .size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = stringResource(R.string.global_search),
                    tint = MayasTheme.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (showAddFriendButton) {
                IconButton(onClick = onAddFriendClick, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = Icons.Default.PersonAdd,
                        contentDescription = stringResource(R.string.add_friends),
                        tint = MayasTheme.Accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(onClick = onMenuClick, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.open_menu),
                    tint = MayasTheme.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun HeaderSearchPill(query: String, onQueryChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(MayasTheme.SurfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = MayasTheme.TextSecondary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(12.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_chats_hint),
                    color = MayasTheme.TextSecondary.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = MayasTheme.TextPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(MayasTheme.Accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.clear_search_action),
                    tint = MayasTheme.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun FolderChipsRow(chips: List<FolderChipItem>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MayasTheme.SurfaceVariant.copy(alpha = 0.6f))
    ) {
        LazyRow(
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(chips, key = { it.key }) { chip -> FolderChip(chip) }
        }
    }
}

@Composable
private fun FolderChip(chip: FolderChipItem) {
    val background by animateColorAsState(
        targetValue = if (chip.selected) MayasTheme.Accent.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(200),
        label = "chipBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (chip.selected) MayasTheme.Accent else MayasTheme.TextPrimary,
        animationSpec = tween(200),
        label = "chipText"
    )
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(background)
            .clickable(onClick = chip.onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = chip.label,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        if (chip.count > 0) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (chip.selected) MayasTheme.Accent else MayasTheme.SurfaceVariant)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${chip.count}",
                    color = if (chip.selected) MayasTheme.OnAccent else MayasTheme.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private val EmptyStatusLabel: () -> String = { "" }

@Composable
internal fun ConnectionLabel(
    label: () -> String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    Text(
        text = label(),
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}
