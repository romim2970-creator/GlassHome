package com.glasshome.tv

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.widget.Toast

class TvInputsController(private val context: Context) {

    fun listHardwareInputs(): List<InputSourceItem> {
        val tim = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            ?: return emptyList()

        return try {
            tim.tvInputList
                .filter { it.isPassthroughInput }
                .sortedBy { it.loadLabel(context).toString() }
                .map { info ->
                    val label = info.loadCustomLabel(context)?.toString()
                        ?: info.loadLabel(context).toString()
                    val state = try { tim.getInputState(info.id) } catch (_: Exception) {
                        TvInputManager.INPUT_STATE_CONNECTED_STANDBY
                    }
                    InputSourceItem(
                        id = info.id,
                        label = label,
                        typeName = describeType(info.type),
                        isPassthrough = true,
                        connected = state == TvInputManager.INPUT_STATE_CONNECTED
                    )
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun switchTo(inputId: String): Boolean {
        val uri = TvContract.buildChannelUriForPassthroughInput(inputId)
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            Toast.makeText(context, "TV input player not available for this port.", Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun describeType(type: Int): String = when (type) {
        TvInputInfo.TYPE_HDMI -> "HDMI"
        TvInputInfo.TYPE_COMPOSITE -> "AV"
        TvInputInfo.TYPE_COMPONENT -> "Component"
        TvInputInfo.TYPE_DISPLAY_PORT -> "DisplayPort"
        TvInputInfo.TYPE_TUNER -> "Tuner"
        else -> "Input"
    }
}
