package com.runout.app.ui

import androidx.compose.ui.semantics.SemanticsNode
import com.runout.engine.model.TableSpec

/**
 * Where [table] sits inside the drawn canvas of the Plan screen (inline, or [fitContainer] for the fullscreen table), which
 * keeps a margin round the rails: the geometry the canvas itself uses, for a test that presses on a ball or a handle by its
 * place on the table.
 */
internal fun SemanticsNode.planTableGeometry(table: TableSpec, fitContainer: Boolean = false): TableCanvasGeometry {
    val width = size.width.toFloat()
    val height = size.height.toFloat()
    val requestedPx = with(layoutInfo.density) { TABLE_MARGIN.toPx() }
    return computeTableCanvasGeometry(width, height, table, tableMarginPx(width, height, requestedPx, fitContainer))
}
