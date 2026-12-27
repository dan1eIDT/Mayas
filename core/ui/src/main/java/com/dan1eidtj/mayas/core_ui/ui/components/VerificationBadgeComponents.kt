package com.dan1eidtj.mayas.core_ui.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dan1eidtj.mayas.core.ui.theme.MayasTheme

private fun rankIcon(rank: com.dan1eidtj.data.Rank): ImageVector? = when (rank) {
    com.dan1eidtj.data.Rank.USER -> null // обычный юзер — бейджа нет
    com.dan1eidtj.data.Rank.MODERATOR -> Icons.Default.Shield
    com.dan1eidtj.data.Rank.ADMIN -> Icons.Default.AdminPanelSettings
    com.dan1eidtj.data.Rank.OWNER -> Icons.Default.WorkspacePremium
}

private fun rankColor(rank: com.dan1eidtj.data.Rank): Color = when (rank) {
    com.dan1eidtj.data.Rank.USER -> Color.Unspecified
    com.dan1eidtj.data.Rank.MODERATOR -> Color(0xFF4FC3F7)   // голубой
    com.dan1eidtj.data.Rank.ADMIN -> Color(0xFFFF7043)       // оранжевый
    com.dan1eidtj.data.Rank.OWNER -> Color(0xFFFFD54F)       // золотой
}

@Composable
fun AdminLevelBadge(
    rank: com.dan1eidtj.data.Rank,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 16.dp
) {
    val icon = rankIcon(rank) ?: return
    Icon(
        icon,
        contentDescription = rank.label,
        tint = rankColor(rank),
        modifier = modifier.size(size)
    )
}

@Composable
fun VerificationBadge(
    info: com.dan1eidtj.data.VerificationInfo,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 16.dp,
    onClick: (() -> Unit)? = null
) {
    if (!info.verified) return

    Icon(
        Icons.Default.Verified,
        contentDescription = info.type.label,
        tint = MayasTheme.Accent,
        modifier = modifier
            .size(size)
            .then(
                if (onClick != null) Modifier.clickable { onClick() } else Modifier
            )
    )
}

@Composable
fun VerificationInfoDialog(
    info: com.dan1eidtj.data.VerificationInfo,
    onDismiss: () -> Unit
) {
    if (!info.verified) return

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Default.Verified, contentDescription = null, tint = MayasTheme.Accent)
        },
        title = {
            Text("✓ ${info.type.label}", color = MayasTheme.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column {
                Text(
                    when (info.type) {
                        is com.dan1eidtj.data.VerificationType.Official ->
                            "Этот аккаунт подтверждён как официальный."
                        is com.dan1eidtj.data.VerificationType.Developer ->
                            "Этот аккаунт принадлежит разработчику Mayas."
                        is com.dan1eidtj.data.VerificationType.Trusted ->
                            "Этот аккаунт отмечен как доверенное лицо."
                        is com.dan1eidtj.data.VerificationType.Company ->
                            "Этот аккаунт представляет компанию."
                        is com.dan1eidtj.data.VerificationType.Unknown ->
                            "Этот аккаунт верифицирован."
                    },
                    color = MayasTheme.TextSecondary,
                    fontSize = 14.sp
                )
                if (info.verifiedBy != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        buildAnnotatedString {
                            append("Verified by ")
                            withStyle(
                                SpanStyle(
                                    color = if (info.isByConsole) Color(0xFFFF5252) else MayasTheme.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            ) {
                                append(info.verifiedBy)
                            }
                        },
                        fontSize = 13.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Понятно") }
        },
        containerColor = MayasTheme.Surface
    )
}
