package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.coui.*
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon

internal class EtaToolbarAction(val label: String, val icon: ImageVector, val enabled: Boolean = true, val run: () -> Unit)

/** At most two buttons: retain the primary action and collect the rest behind More. */
@Composable
internal fun EtaToolbarActions(vararg actions: EtaToolbarAction) {
    if (actions.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val anchor = rememberEtaMenuAnchor()
    EtaFloatingSurface(Modifier, EtaTheme.shapes.radiusFull, capsule = true, onClick = null, wrapContent = true) {
        Row {
            actions.take(if (actions.size > 2) 1 else 2).forEach { a ->
                EtaIconButton(onClick = a.run, enabled = a.enabled) { Icon(a.icon, a.label) }
            }
            if (actions.size > 2) EtaIconButton(modifier = Modifier.etaMenuAnchor(anchor), onClick = { anchor.open { open = true } }) {
                Icon(EtaSymbols.MoreHoriz, stringResource(R.string.eta_more))
            }
        }
    }
    EtaContextMenu(show = open, onDismiss = { open = false }, couiAnchor = anchor) {
        actions.drop(1).forEach { a -> EtaMenuItem(a.label, onClick = { open = false; a.run() }, icon = a.icon, enabled = a.enabled) }
    }
}
