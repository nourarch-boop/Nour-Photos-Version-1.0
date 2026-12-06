package com.nour.photo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val DockGlass = Color(0xFF151B26)
private val DockGold = Color(0xFFFBBF24)

internal data class PhotoDockAction(
    val label: String,
    val icon: ImageVector,
    val tint: Color = Color.White,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

@Composable
internal fun PhotoGalleryDock(
    expanded: Boolean,
    selectedCount: Int,
    isGridView: Boolean,
    selectedFolder: String,
    onGallery: () -> Unit,
    onAlbums: () -> Unit,
    onFavorites: () -> Unit,
    onView: () -> Unit,
    onToggleTools: () -> Unit,
    onDismissTools: () -> Unit,
    actions: List<PhotoDockAction>
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val menuWidth = minOf(240.dp, maxWidth - 32.dp)
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.matchParentSize()
        ) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = .24f)).clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Close photo tools",
                    onClick = onDismissTools
                )
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + slideInVertically { it / 2 } +
                scaleIn(initialScale = .78f, transformOrigin = TransformOrigin(.5f, 1f)),
            exit = fadeOut() + slideOutVertically { it / 2 } +
                scaleOut(targetScale = .78f, transformOrigin = TransformOrigin(.5f, 1f)),
            modifier = Modifier.padding(bottom = 86.dp)
        ) {
            LazyColumn(
                modifier = Modifier.width(menuWidth).heightIn(max = (maxHeight - 110.dp).coerceAtLeast(54.dp)),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                itemsIndexed(actions) { index, action ->
                    val fraction = if (actions.size > 1) index.toFloat() / (actions.size - 1) else .5f
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = DockGlass.copy(alpha = .86f),
                        border = BorderStroke(1.2.dp, DockGold.copy(alpha = if (action.enabled) .55f else .22f)),
                        shadowElevation = 12.dp,
                        modifier = Modifier.width((menuWidth - 60.dp).coerceAtLeast(90.dp)).graphicsLayer {
                            translationX = (sin(fraction * PI).toFloat() * 34f - 8f).dp.toPx()
                            rotationZ = cos(fraction * PI).toFloat() * -2.6f
                        }
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable(
                                enabled = action.enabled, role = Role.Button, onClick = action.onClick
                            ).padding(horizontal = 14.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val opacity = if (action.enabled) 1f else .45f
                            Icon(action.icon, contentDescription = null,
                                tint = action.tint.copy(alpha = opacity), modifier = Modifier.size(19.dp))
                            Text(action.label, color = Color.White.copy(alpha = opacity), fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Surface(
            color = DockGlass.copy(alpha = .76f),
            shape = RoundedCornerShape(30.dp),
            border = BorderStroke(1.2.dp, Color.White.copy(alpha = .24f)),
            shadowElevation = 14.dp,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                .widthIn(max = 560.dp).fillMaxWidth()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PhotoDockItem("Gallery", Icons.Rounded.PhotoLibrary, onGallery, Modifier.weight(1f),
                    active = selectedFolder == "All", tint = Color(0xFF38BDF8))
                PhotoDockItem("Albums", Icons.Rounded.Folder, onAlbums, Modifier.weight(1f),
                    active = selectedFolder != "All" && selectedFolder != "Favorites", tint = DockGold)
                PhotoDockItem("Favorites",
                    if (selectedFolder == "Favorites") Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    onFavorites, Modifier.weight(1.25f), active = selectedFolder == "Favorites",
                    tint = DockGold, featured = true)
                PhotoDockItem(if (isGridView) "Grid" else "List",
                    if (isGridView) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList,
                    onView, Modifier.weight(1f), tint = Color(0xFFA78BFA))
                PhotoDockItem(
                    if (selectedCount > 0) "Tools ($selectedCount)" else "Tools",
                    if (expanded) Icons.Rounded.Close else Icons.Rounded.Tune,
                    onToggleTools, Modifier.weight(1f), active = expanded, tint = Color(0xFF34D399)
                )
            }
        }
    }
}

@Composable
private fun PhotoDockItem(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    tint: Color,
    featured: Boolean = false
) {
    val shape = RoundedCornerShape(if (featured) 20.dp else 16.dp)
    val background = when {
        active -> tint.copy(alpha = .20f)
        featured -> Color.White.copy(alpha = .12f)
        else -> Color.Transparent
    }
    Column(
        modifier = modifier.heightIn(min = 44.dp)
            .clip(shape)
            .background(background)
            .then(if (featured) Modifier.border(1.dp, tint.copy(alpha = if (active) .75f else .32f), shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        Icon(icon, contentDescription = null, tint = if (active || featured) tint else Color.White.copy(alpha = .88f),
            modifier = Modifier.size(20.dp))
        Text(label, color = if (active) tint else Color.White.copy(alpha = .88f), fontSize = 10.sp,
            fontWeight = if (active || featured) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
