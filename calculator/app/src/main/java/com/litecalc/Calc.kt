package com.litecalc

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.pow
import kotlin.math.sqrt

/** Penghitung ekspresi dengan BigDecimal, sehingga 0,1 + 0,2 tepat 0,3. */
class Calc private constructor(private val s: String) {
    private data class V(val n: BigDecimal, val pct: Boolean = false)
    private var i = 0
    private val mc = MathContext.DECIMAL64
    private fun eat(c: Char): Boolean = if (i < s.length && s[i] == c) { i++; true } else false

    private fun expr(): BigDecimal {
        var a = term().n
        while (true) {
            val plus = if (eat('+')) true else if (eat('−')) false else return a
            val t = term()
            val b = if (t.pct) a.multiply(t.n, mc) else t.n // 200 + 10% = 220
            a = if (plus) a.add(b, mc) else a.subtract(b, mc)
        }
    }
    private fun term(): V {
        var a = unary()
        while (true) {
            a = if (eat('×')) V(a.n.multiply(unary().n, mc))
            else if (eat('÷')) V(a.n.divide(unary().n, mc))
            else if (i < s.length && (s[i] == '(' || s[i] == '√')) V(a.n.multiply(unary().n, mc))
            else return a
        }
    }
    private fun unary(): V {
        if (eat('−')) return unary().let { V(it.n.negate(), it.pct) }
        if (eat('√')) return V(BigDecimal.valueOf(sqrt(unary().n.toDouble())).round(mc))
        var v = V(primary())
        while (eat('%')) v = V(v.n.divide(BigDecimal(100), mc), true)
        if (eat('^')) {
            val e = unary().n
            val whole = e.stripTrailingZeros().scale() <= 0 && e.abs() <= BigDecimal(999)
            v = V(if (whole) v.n.pow(e.toInt(), mc)
            else BigDecimal.valueOf(v.n.toDouble().pow(e.toDouble())).round(mc))
        }
        return v
    }
    private fun primary(): BigDecimal {
        if (eat('(')) { val v = expr(); eat(')'); return v }
        val m = NUMBER.matchAt(s, i) ?: throw ArithmeticException()
        i += m.value.length
        return BigDecimal(m.value)
    }

    companion object {
        private val NUMBER = Regex("(\\d+(\\.\\d*)?|\\.\\d+)(E[+-]?\\d+)?")
        fun eval(text: String): String? = try {
            val c = Calc(text)
            val r = c.expr().stripTrailingZeros()
            require(c.i == text.length)
            val big = r.signum() != 0 && (r.precision() - r.scale() > 16 || r.precision() - r.scale() < -9)
            (if (big) r.toString() else r.toPlainString()).replaceFirst(Regex("^-"), "−")
        } catch (e: Exception) { null }
    }
}
