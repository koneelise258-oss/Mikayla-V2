package com.example.mikayala.ui.chat

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Stable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.mikayala.ui.screens.autoCapitalizeMessageInput

@Stable
class ChatInputState(val field: TextFieldState) {
    /** Compatible avec insert() et backspace() existants. */
    var value: TextFieldValue
        get() = TextFieldValue(this.field.text.toString(), this.field.selection)
        set(v) {
            this.field.edit {
                replace(0, length, v.text)
                selection = TextRange(
                    v.selection.start.coerceIn(0, length),
                    v.selection.end.coerceIn(0, length)
                )
            }
        }

    val text: String get() = this.field.text.toString()

    fun clear() {
        value = TextFieldValue()
    }
}

/** Ne change que la lettre concernée, sans réécrire tout le texte. */
object AutoCapitalize : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        val current = asCharSequence().toString()
        val wanted = autoCapitalizeMessageInput(current, originalText.toString())
        if (wanted.length != current.length) return
        for (i in current.indices) {
            if (current[i] != wanted[i]) replace(i, i + 1, wanted[i].toString())
        }
    }
}
