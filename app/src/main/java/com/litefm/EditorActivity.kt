package com.litefm

import android.app.*
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import java.io.File
import java.nio.ByteBuffer

class EditorActivity : Activity() {
    companion object {
        val TEXT = ("txt md log csv json xml html htm css js ts kt kts java c h cpp hpp cs py rb go rs php " +
            "swift dart lua sh bat sql yml yaml toml ini conf properties gradle").split(" ").toSet()
        private const val MAX = 512 * 1024
    }
    private lateinit var edit: EditText
    private var original = ""

    override fun onCreate(state: Bundle?) {
        Ui.apply(this); super.onCreate(state)
        val file = File(intent.getStringExtra("path") ?: return finish())
        val text = try {
            require(file.length() <= MAX)
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file.readBytes())).toString() // tolak non UTF-8
        } catch (e: Exception) {
            Toast.makeText(this, R.string.cannot_edit, Toast.LENGTH_LONG).show(); return finish()
        }
        original = text
        edit = EditText(this).apply {
            id = 1; setText(text); typeface = Typeface.MONOSPACE; textSize = 14f
            gravity = Gravity.TOP; background = null; setTextColor(Ui.fg(this@EditorActivity))
        }
        val save = Button(this).apply {
            this.text = "💾 ${file.name}"; isAllCaps = false
            setOnClickListener {
                val ok = try {
                    val tmp = File.createTempFile("save", ".tmp", file.parentFile)
                    tmp.writeText(edit.text.toString())
                    tmp.renameTo(file).also { if (!it) tmp.delete() }
                } catch (e: Exception) { false }
                if (ok) original = edit.text.toString()
                Toast.makeText(context, if (ok) R.string.saved else R.string.failed, Toast.LENGTH_SHORT).show()
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = Ui.bg(this@EditorActivity)
            addView(save); addView(edit, LinearLayout.LayoutParams(-1, 0, 1f))
        })
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!::edit.isInitialized || edit.text.toString() == original) return finish()
        AlertDialog.Builder(this).setMessage(R.string.discard)
            .setPositiveButton(android.R.string.ok) { _, _ -> finish() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
}
