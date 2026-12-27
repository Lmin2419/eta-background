package io.github.mangi.eta.ui.screens.characters

import androidx.compose.ui.platform.LocalDensity
import io.github.mangi.eta.ui.components.ActionGlyph
import io.github.mangi.eta.ui.components.StrokeKind
import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.roleplay.CharacterProfile
import io.github.mangi.eta.ui.components.CharacterAvatar
import io.github.mangi.eta.ui.components.rememberCharacterImage
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 角色卡竖版比例与原版角色卡图一致（2:3），裁剪时保留人物上半身。 */
internal const val CharacterPortraitAspect = 2f / 3f
internal val CharacterPortraitCorner = 20.dp

/**
 * 角色库卡片：整张图铺满，有照片时底部渐暗承载名字与标签（没照片的字标卡是纯色底，不压暗），避免图文分栏显得像设置项。
 * 收藏星标悬浮在右上角，点击不进入详情。
 */
@Composable
internal fun CharacterPortraitCard(
    profile: CharacterProfile,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val card = profile.card
    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(CharacterPortraitAspect)
            .squircleClip(CharacterPortraitCorner)
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
    ) {
        val image = rememberCharacterImage(profile.avatarPath, maxWidth.coerceAtLeast(maxHeight))
        CharacterAvatar(
            name = card.name,
            avatarPath = profile.avatarPath,
            // 字标是独立图形，按卡宽过半取高，在大字体下给收藏和名字留足位置。
            size = if (image == null) maxWidth * .86f / LocalDensity.current.fontScale.coerceAtLeast(1f)
                else maxWidth.coerceAtLeast(maxHeight),
            shape = RectangleShape,
            image = image,
            modifier = Modifier.fillMaxSize(),
        )
        // 照片底部压暗，名字和标签才看得清；没照片的字标卡是纯色底（白字对比度 ≥ 4.6），不压暗，保持扁平。
        if (image != null) Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.72f),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleFavorite),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(EtaTheme.colors.surfaceRaised, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                ActionGlyph(
                    kind = StrokeKind.Favorite, end = card.favorite,
                    label = stringResource(if (card.favorite) R.string.character_action_unfavorite else R.string.character_action_favorite),
                    modifier = Modifier.size(16.dp),
                    color = if (card.favorite) FavoriteColor else EtaTheme.colors.textSecondary,
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = card.name,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = if (card.tags.isEmpty()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (card.tags.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    card.tags.take(2).forEach { tag -> PortraitTag(tag) }
                }
            }
        }
    }
}

@Composable
private fun PortraitTag(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote2,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        // 压暗的小胶囊：字标卡底色、照片暗部上白字都在 4.5 以上（白色半透明底会把底色提亮，只有 3.2）。
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.24f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** 收藏属于界面选择状态；照片遮罩与角色身份色独立保留。 */
internal val FavoriteColor: Color
    @Composable get() = EtaTheme.colors.accent

/**
 * 网格末尾的新建卡：与角色卡同尺寸的描边占位，上半区新建、下方导入两个入口，
 * 视觉上弱于真实角色，不抢主内容。
 */
@Composable
internal fun CharacterAddTile(
    enabled: Boolean,
    onCreate: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .aspectRatio(CharacterPortraitAspect)
            .squircleClip(CharacterPortraitCorner)
            .background(colors.surfaceContainer)
            .squircleBorder(0.5.dp, colors.outline.copy(alpha = 0.5f), CharacterPortraitCorner),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onCreate),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(colors.primary.copy(alpha = 0.1f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(EtaSymbols.Add, contentDescription = null, modifier = Modifier.size(24.dp), tint = colors.primary)
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.character_action_new), style = MiuixTheme.textStyles.body2, fontWeight = FontWeight.Medium, color = colors.onSurface)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(colors.outline.copy(alpha = 0.4f)),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onImport)
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(EtaSymbols.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.onSurfaceVariantSummary)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.character_action_import_card), style = MiuixTheme.textStyles.footnote1, color = colors.onSurfaceVariantSummary)
        }
    }
}
