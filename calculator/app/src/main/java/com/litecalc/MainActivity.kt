package com.litecalc

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.drawable.*
import android.os.Bundle
import android.view.*
import android.widget.*
import java.text.DecimalFormatSymbols

class MainActivity : Activity() {
    private var expr = ""
    private var solved = false
    private var mode = 0   // tema: terang, gelap, gradient
    private var format = 0 // angka: otomatis, 1.234,5 atau 1,234.5
    private lateinit var input: TextView
    private lateinit var preview: TextView
    private val prefs by lazy { getSharedPreferences("calc", 0) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val comma get() = format == 1 ||
        format == 0 && DecimalFormatSymbols.getInstance(resources.configuration.locales[0]).decimalSeparator != '.'

    private fun pretty(s: String): String {
        val dec = if (comma) "," else "."
        val group = if (comma) "." else ","
        return Regex("(E[+-]?\\d+)|(\\d+)(\\.\\d*)?").replace(s) { m ->
            if (m.groupValues[1].isNotEmpty()) m.value
            else m.groupValues[2].reversed().chunked(3).joinToString(group).reversed() + m.groupValues[3].replace(".", dec)
        }
    }

    override fun onCreate(state: Bundle?) {
        mode = prefs.getInt("theme", 0); format = prefs.getInt("format", 0)
        setTheme(if (mode == 0) android.R.style.Theme_Material_Light_NoActionBar else android.R.style.Theme_Material_NoActionBar)
        super.onCreate(state)
        expr = state?.getString("expr") ?: ""; solved = state?.getBoolean("solved") ?: false
        val fg = if (mode == 0) 0xFF1B1B1F.toInt() else Color.WHITE

        fun text(size: Float) = TextView(this).apply {
            textSize = size; setTextColor(fg); gravity = Gravity.END or Gravity.BOTTOM; textDirection = View.TEXT_DIRECTION_LTR
        }
        input = text(40f); preview = text(24f).apply { alpha = .6f }
        input.setOnLongClickListener {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("calc", preview.text.ifEmpty { input.text }))
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show(); true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = if (mode == 2) GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF23155B.toInt(), 0xFF6A1B7A.toInt(), 0xFF0B5563.toInt()))
            else ColorDrawable(if (mode == 0) 0xFFF6F4FB.toInt() else 0xFF121216.toInt())
        }
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(input) }, LinearLayout.LayoutParams(-1, 0, 2f))
        root.addView(preview)

        for (row in listOf("H F T √ ^ ⌫", "C ( ) ÷", "7 8 9 ×", "4 5 6 −", "1 2 3 +", "0 . % =")) {
            val line = LinearLayout(this)
            for (key in row.split(" ")) {
                val b = Button(this).apply {
                    text = when (key) { "H" -> "🕘"; "F" -> if (comma) "0,0" else "0.0"; "T" -> "🎨"
                        "." -> if (comma) "," else "."; else -> key }
                    textSize = if (row.startsWith("H")) 16f else 26f; isAllCaps = false
                    setTextColor(if (key == "=") Color.WHITE else fg)
                    background = RippleDrawable(android.content.res.ColorStateList.valueOf(0x556750A4),
                        GradientDrawable().apply {
                            cornerRadius = dp(22).toFloat()
                            setColor(when {
                                key == "=" -> 0xFF6750A4.toInt()
                                key in listOf("÷", "×", "−", "+") -> 0x556750A4
                                mode == 0 -> Color.WHITE
                                else -> 0x22FFFFFF
                            })
                        }, null)
                    setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); press(key) }
                    if (key == "⌫") setOnLongClickListener { press("C"); true }
                }
                line.addView(b, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            root.addView(line, LinearLayout.LayoutParams(-1, 0, if (row.startsWith("H")) .7f else 1f))
        }
        setContentView(root); show()
    }

    override fun onSaveInstanceState(o: Bundle) {
        super.onSaveInstanceState(o); o.putString("expr", expr); o.putBoolean("solved", solved)
    }

    private fun press(k: String) {
        when (k) {
            "T" -> { prefs.edit().putInt("theme", (mode + 1) % 3).apply(); recreate(); return }
            "F" -> { prefs.edit().putInt("format", (format + 1) % 3).apply(); recreate(); return }
            "H" -> { history(); return }
            "C" -> expr = ""
            "⌫" -> expr = expr.dropLast(1)
            "=" -> {
                val r = Calc.eval(expr)
                if (r == null) { if (expr.isNotEmpty()) preview.setText(R.string.error); return }
                if (r != expr) save("$expr=$r")
                expr = r; solved = true; show(); return
            }
            else -> {
                if (solved && (k[0].isDigit() || k in listOf(".", "(", "√"))) expr = ""
                if (expr.length < 200) add(k)
            }
        }
        solved = false; show()
    }
    private fun add(k: String) {
        val last = expr.lastOrNull()
        val number = expr.takeLastWhile { it.isDigit() || it == '.' }
        when {
            k == "." -> if ('.' !in number) expr += if (number.isEmpty()) "0." else "."
            k in listOf("+", "×", "÷", "^") || k == "−" && last != '×' && last != '÷' && last != '^' -> {
                val base = expr.trimEnd('+', '−', '×', '÷', '^')
                if (base.isNotEmpty() && !base.endsWith("(")) expr = base + k
                else if (k == "−") expr = base + k
            }
            else -> expr += k
        }
    }
    private fun show() {
        input.text = if (expr.isEmpty()) "0" else pretty(expr)
        val r = if (solved) null else Calc.eval(expr)
        preview.text = if (r == null || r == expr) "" else pretty(r)
    }

    private fun items() = prefs.getString("history", "")!!.split("\n").filter { it.isNotEmpty() }
    private fun save(line: String) =
        prefs.edit().putString("history", (listOf(line) + items()).take(30).joinToString("\n")).apply()
    private fun history() {
        val list = items()
        val d = AlertDialog.Builder(this).setTitle(R.string.history)
            .setNegativeButton(android.R.string.cancel, null)
        if (list.isEmpty()) d.setMessage(R.string.empty)
        else d.setItems(list.map { pretty(it).replace("=", " = ") }.toTypedArray()) { _, i ->
            expr = list[i].substringAfter("="); solved = true; show()
        }.setNeutralButton(R.string.clear) { _, _ -> prefs.edit().remove("history").apply() }
        d.show()
    }
}
