package pe.vizka.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.BitmapDrawable
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import pe.vizka.app.MainActivity
import pe.vizka.app.R
import pe.vizka.app.VizkaApp
import pe.vizka.app.domain.engine.StateMessages
import pe.vizka.app.domain.engine.XpEngine
import pe.vizka.app.domain.model.PetState
import pe.vizka.app.service.MonitoringService
import pe.vizka.app.ui.PetSprites

/**
 * Widget de pantalla de inicio: la mascota siempre a la vista.
 *
 * Refuerza el objetivo del proyecto —acompañar sin exigir atención— y hace que
 * el usuario vea su estado sin abrir nada. El dibujo se compone en un Bitmap
 * porque un widget no puede superponer imágenes con precisión de píxel.
 */
class VizkaWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { render(context, manager, it) }
    }

    companion object {

        /** Repinta todos los widgets. Lo llama el servicio al cambiar el estado. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, VizkaWidget::class.java))
            if (ids.isEmpty()) return
            ids.forEach { render(context, manager, it) }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val app = VizkaApp.from(context)
            val progreso = app.progress.state.value
            val nivel = XpEngine.levelFor(progreso.totalXp)
            val estado = MonitoringService.status.value?.state ?: PetState.SLEEPY
            val nombre = app.settings.displayName()

            val views = RemoteViews(context.packageName, R.layout.widget_vizka).apply {
                setImageViewBitmap(R.id.widget_pet, composePet(context, nivel, estado))
                setTextViewText(R.id.widget_title, StateMessages.title(estado, nombre))
                setTextViewText(
                    R.id.widget_subtitle,
                    "${XpEngine.LEVEL_NAMES[nivel]} · ${progreso.focusedMinutesToday} min hoy",
                )
                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context, 0,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
            manager.updateAppWidget(id, views)
        }

        /** Amplía el sprite de la etapa y el estado sin suavizarlo. */
        private fun composePet(context: Context, level: Int, state: PetState): Bitmap {
            val escala = 3
            val lado = PetSprites.SPRITE_PX * escala

            val salida = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
            val lienzo = Canvas(salida)
            // FILTER_BITMAP desactivado: con filtrado el pixel art se emborrona.
            // Y sin tinte: los sprites ya vienen en color.
            val pincel = Paint().apply {
                isFilterBitmap = false
                isAntiAlias = false
            }

            val d = ResourcesCompat.getDrawable(
                context.resources, PetSprites.spriteFor(level, state), null)
            (d as? BitmapDrawable)?.bitmap?.let {
                lienzo.drawBitmap(it, null, android.graphics.Rect(0, 0, lado, lado), pincel)
            }
            return salida
        }
    }
}
