package com.ape.crystalagent

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff

/**
 * [FIX OSD-DOBLE 2026-12-08] Variante B: para overlays dibujados con Canvas propio
 * (el caso del panel grande com.ape.liveosd si `dumpsys window windows` muestra UNA
 * sola ventana con texto doble).
 *
 * SINTOMA QUE JUSTIFICA ESTA VIA: una unica ventana del OSD cuyo contenido muestra
 * dos estados superpuestos (ej. "Buffer N/D" y "Buffer 5.1 s" a la vez). La vista
 * reutiliza un Canvas/hardware layer sin borrar: cada refresh DIBUJA ENCIMA del frame
 * anterior en vez de reemplazarlo.
 *
 * USO: en el onDraw()/render loop del overlay del OSD, la PRIMERA operacion de cada
 * frame debe ser limpiar el lienzo:
 *
 *     override fun onDraw(canvas: Canvas) {
 *         OsdCanvasClear.clear(canvas)   // <- ANTES de pintar cualquier linea
 *         ...dibujar panel...
 *     }
 *
 * Si el OSD dibuja en un Bitmap/hardware layer reutilizado, aplicar el mismo clear
 * sobre el canvas de ese layer en cada frame. Coste: despreciable (un fillRect).
 * Sin esto, alpha-compositing acumula el texto del ciclo anterior y produce el
 * doble borde y el texto fantasma fotografiados el 2026-12-08.
 */
object OsdCanvasClear {
    @JvmStatic
    fun clear(canvas: Canvas) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
    }
}
