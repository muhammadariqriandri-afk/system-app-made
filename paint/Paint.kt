import java.awt.*
import java.awt.event.*
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.*
import javax.swing.filechooser.FileNameExtensionFilter

val prefs: java.util.prefs.Preferences = java.util.prefs.Preferences.userRoot().node("litepaint")
val LANGS = arrayOf("English", "Indonesia", "Español", "العربية", "中文")
val TOOLS = arrayOf("pencil", "brush", "eraser", "line", "rect", "oval", "fill", "pick", "text")
val WORDS = mapOf(
    "new" to "New|Baru|Nuevo|جديد|新建", "open" to "Open|Buka|Abrir|فتح|打开", "save" to "Save|Simpan|Guardar|حفظ|保存",
    "undo" to "Undo|Urungkan|Deshacer|تراجع|撤销", "redo" to "Redo|Ulangi|Rehacer|إعادة|重做", "color" to "Color|Warna|Color|اللون|颜色",
    "theme" to "Theme|Tema|Tema|السمة|主题", "size" to "Size|Ukuran|Tamaño|الحجم|粗细", "filled" to "Filled|Isi penuh|Relleno|مملوء|填充",
    "pencil" to "Pencil|Pensil|Lápiz|قلم|铅笔", "brush" to "Brush|Kuas|Pincel|فرشاة|画笔", "eraser" to "Eraser|Penghapus|Borrador|ممحاة|橡皮",
    "line" to "Line|Garis|Línea|خط|直线", "rect" to "Rectangle|Persegi|Rectángulo|مستطيل|矩形", "oval" to "Oval|Oval|Óvalo|بيضاوي|椭圆",
    "fill" to "Fill|Ember cat|Cubo|تعبئة|填色", "pick" to "Pick color|Pipet|Cuentagotas|قطارة|取色", "text" to "Text|Teks|Texto|نص|文字",
    "unsaved" to "Discard unsaved changes?|Buang perubahan yang belum disimpan?|¿Descartar los cambios?|تجاهل التغييرات؟|放弃未保存的更改？",
    "overwrite" to "Replace existing file?|Timpa file yang ada?|¿Reemplazar el archivo?|استبدال الملف؟|替换现有文件？",
    "error" to "Operation failed|Operasi gagal|La operación falló|فشلت العملية|操作失败")

class Glyph(private val key: String, private val tint: () -> Color) : Icon {
    override fun getIconWidth() = 24
    override fun getIconHeight() = 24
    override fun paintIcon(c: Component?, g: Graphics, x: Int, y: Int) {
        val d = g.create() as Graphics2D
        d.translate(x, y)
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        d.color = tint()
        d.stroke = BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        fun path(vararg p: Int) { for (i in 0 until p.size - 3 step 2) d.drawLine(p[i], p[i + 1], p[i + 2], p[i + 3]) }
        when (key) {
            "pencil" -> path(4, 20, 6, 14, 17, 3, 21, 7, 10, 18, 4, 20)
            "brush" -> { path(20, 3, 11, 13); d.fillOval(4, 12, 9, 9) }
            "eraser" -> { path(3, 15, 13, 5, 20, 12, 12, 20, 8, 20, 3, 15); path(8, 10, 15, 17) }
            "line" -> path(4, 20, 20, 4)
            "rect" -> d.drawRect(3, 5, 18, 14)
            "oval" -> d.drawOval(3, 4, 18, 16)
            "fill" -> { path(4, 11, 11, 4, 18, 11, 11, 18, 4, 11); d.fillOval(17, 15, 5, 6) }
            "pick" -> { path(4, 20, 14, 10); path(12, 6, 18, 12); d.fillOval(14, 3, 7, 7) }
            "text" -> { path(5, 5, 19, 5); path(12, 5, 12, 20) }
            "new" -> path(6, 3, 14, 3, 19, 8, 19, 21, 6, 21, 6, 3)
            "open" -> path(3, 19, 3, 5, 9, 5, 12, 8, 21, 8, 21, 19, 3, 19)
            "save" -> { path(4, 4, 17, 4, 20, 7, 20, 20, 4, 20, 4, 4); d.drawRect(8, 13, 8, 7) }
            "undo" -> { path(9, 4, 4, 9, 9, 14); path(4, 9, 15, 9, 20, 14, 18, 20) }
            "redo" -> { path(15, 4, 20, 9, 15, 14); path(20, 9, 9, 9, 4, 14, 6, 20) }
            "theme" -> { d.drawOval(3, 3, 18, 18); d.fillArc(3, 3, 18, 18, 90, 180) }
            else -> { d.fillOval(3, 3, 18, 18) }
        }
        d.dispose()
    }
}

class App : JFrame("LitePaint") {
    private var mode = prefs.getInt("theme", 0) // 0 light, 1 dark, 2 gradient
    private var lang = prefs.getInt("lang", if (java.util.Locale.getDefault().language == "in" || java.util.Locale.getDefault().language == "id") 1 else 0).coerceIn(0, 4)
    private var img = blank(1000, 650)
    private var tool = "pencil"
    private var ink = Color.BLACK
    private var thick = 4
    private var filled = false
    private var zoom = 1.0
    private var dirty = false
    private var start: Point? = null
    private var end: Point? = null
    private val undo = ArrayDeque<BufferedImage>()
    private val redo = ArrayDeque<BufferedImage>()
    private val fg get() = if (mode == 0) Color(0x1B1B1F) else Color.WHITE
    private val shapes = setOf("line", "rect", "oval")

    private val canvas = object : JPanel() {
        override fun getPreferredSize() = Dimension((img.width * zoom).toInt(), (img.height * zoom).toInt())
        override fun paintComponent(g: Graphics) {
            super.paintComponent(g)
            val d = g.create() as Graphics2D
            d.scale(zoom, zoom)
            d.drawImage(img, 0, 0, null)
            if (tool in shapes) draw(d)
            d.dispose()
        }
    }

    private fun t(key: String) = WORDS.getValue(key).split("|")[lang]
    private fun blank(w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB).also {
        val g = it.createGraphics(); g.color = Color.WHITE; g.fillRect(0, 0, w, h); g.dispose()
    }
    private fun copy(src: BufferedImage) = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_ARGB).also {
        val g = it.createGraphics(); g.drawImage(src, 0, 0, null); g.dispose()
    }
    private fun refresh() { canvas.revalidate(); repaint() }
    private fun snapshot() {
        undo.addLast(copy(img)); if (undo.size > 20) undo.removeFirst()
        redo.clear(); dirty = true
    }
    private fun history(from: ArrayDeque<BufferedImage>, to: ArrayDeque<BufferedImage>) {
        if (from.isEmpty() || start != null) return
        to.addLast(img); img = from.removeLast(); dirty = true; refresh()
    }

    private fun draw(d: Graphics2D) {
        val a = start ?: return
        val b = end ?: return
        val soft = tool != "pencil"
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
            if (soft) RenderingHints.VALUE_ANTIALIAS_ON else RenderingHints.VALUE_ANTIALIAS_OFF)
        d.color = if (tool == "eraser") Color.WHITE else ink
        val w = if (tool == "brush" || tool == "eraser") thick * 3 else thick
        d.stroke = BasicStroke(w.toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val x = minOf(a.x, b.x)
        val y = minOf(a.y, b.y)
        val wide = Math.abs(a.x - b.x)
        val high = Math.abs(a.y - b.y)
        when (tool) {
            "rect" -> if (filled) d.fillRect(x, y, wide, high) else d.drawRect(x, y, wide, high)
            "oval" -> if (filled) d.fillOval(x, y, wide, high) else d.drawOval(x, y, wide, high)
            else -> d.drawLine(a.x, a.y, b.x, b.y)
        }
    }
    private fun commit() { val g = img.createGraphics(); draw(g); g.dispose() }

    private fun flood(p: Point) {
        val w = img.width
        val h = img.height
        val px = img.getRGB(0, 0, w, h, null, 0, w)
        val old = px[p.y * w + p.x]
        val new = ink.rgb
        if (old == new) return
        snapshot()
        val stack = ArrayDeque<Int>()
        fun push(i: Int) { if (px[i] == old) { px[i] = new; stack.addLast(i) } }
        push(p.y * w + p.x)
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (i % w > 0) push(i - 1)
            if (i % w < w - 1) push(i + 1)
            if (i >= w) push(i - w)
            if (i < w * (h - 1)) push(i + w)
        }
        img.setRGB(0, 0, w, h, px, 0, w)
    }

    private fun confirm(key: String) =
        JOptionPane.showConfirmDialog(this, t(key), title, JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION
    private fun fail() = JOptionPane.showMessageDialog(this, t("error"))
    private fun canDiscard() = !dirty || confirm("unsaved")
    private fun reset(next: BufferedImage) { img = next; undo.clear(); redo.clear(); dirty = false; refresh() }
    private fun chooser() = JFileChooser(prefs.get("dir", null)).apply {
        fileFilter = FileNameExtensionFilter("PNG, JPG, BMP, GIF", "png", "jpg", "jpeg", "bmp", "gif")
    }
    private fun open() {
        if (!canDiscard()) return
        val c = chooser()
        if (c.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return
        val loaded = runCatching { ImageIO.read(c.selectedFile) }.getOrNull() ?: return fail()
        prefs.put("dir", c.selectedFile.parent)
        reset(copy(loaded))
    }
    private fun save() {
        val c = chooser()
        if (c.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return
        var file: File = c.selectedFile
        if (file.extension.lowercase() !in setOf("png", "jpg", "jpeg", "bmp", "gif")) file = File(file.path + ".png")
        if (file.exists() && !confirm("overwrite")) return
        val type = file.extension.lowercase()
        val out = if (type == "png") img else BufferedImage(img.width, img.height, BufferedImage.TYPE_INT_RGB).also {
            val g = it.createGraphics(); g.drawImage(img, 0, 0, Color.WHITE, null); g.dispose()
        }
        if (runCatching { ImageIO.write(out, type, file) }.getOrDefault(false)) { dirty = false; prefs.put("dir", file.parent) }
        else fail()
    }

    private fun button(key: String, tip: String, on: () -> Boolean = { false }, action: () -> Unit) =
        object : JButton(Glyph(key) { fg }) {
            override fun paintComponent(g: Graphics) {
                val d = g.create() as Graphics2D
                d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                d.color = if (on()) Color(0x67, 0x50, 0xA4, 170) else if (model.isRollover) Color(0x67, 0x50, 0xA4, 80) else Color(128, 128, 128, 30)
                d.fillRoundRect(0, 0, width, height, 14, 14)
                d.dispose()
                super.paintComponent(g)
            }
        }.apply {
            toolTipText = tip; isContentAreaFilled = false; isBorderPainted = false; isFocusPainted = false
            isOpaque = false; preferredSize = Dimension(40, 40); addActionListener { action(); this@App.repaint() }
        }

    private fun build() {
        val root = object : JPanel(BorderLayout()) {
            override fun paintComponent(g: Graphics) {
                val d = g as Graphics2D
                d.paint = when (mode) {
                    0 -> Color(0xF6F4FB)
                    1 -> Color(0x16161C)
                    else -> GradientPaint(0f, 0f, Color(0x23155B), width.toFloat(), height.toFloat(), Color(0x0B5563))
                }
                d.fillRect(0, 0, width, height)
            }
        }
        fun bar(layout: LayoutManager) = JPanel(layout).apply { isOpaque = false }
        val top = bar(FlowLayout(FlowLayout.LEADING))
        top.add(button("new", t("new")) { if (canDiscard()) reset(blank(1000, 650)) })
        top.add(button("open", t("open")) { open() })
        top.add(button("save", t("save")) { save() })
        top.add(button("undo", t("undo")) { history(undo, redo) })
        top.add(button("redo", t("redo")) { history(redo, undo) })
        top.add(JLabel(t("size")).apply { foreground = fg })
        top.add(JSlider(1, 40, thick).apply { isOpaque = false; addChangeListener { thick = value } })
        top.add(JCheckBox(t("filled"), filled).apply { isOpaque = false; foreground = fg; addActionListener { filled = isSelected } })
        top.add(JComboBox(arrayOf("50%", "100%", "200%", "400%")).apply {
            selectedItem = "${(zoom * 100).toInt()}%"
            addActionListener { zoom = (selectedItem as String).dropLast(1).toInt() / 100.0; refresh() }
        })
        top.add(button("theme", t("theme")) {
            mode = (mode + 1) % 3; prefs.putInt("theme", mode); build()
        })
        top.add(JComboBox(LANGS).apply {
            selectedIndex = lang
            addActionListener { lang = selectedIndex; prefs.putInt("lang", lang); SwingUtilities.invokeLater { build() } }
        })

        val side = bar(GridLayout(0, 1, 0, 6))
        TOOLS.forEach { name -> side.add(button(name, t(name), { tool == name }) { tool = name }) }
        val colors = bar(FlowLayout(FlowLayout.LEADING))
        colors.add(button("color", t("color")) { JColorChooser.showDialog(this, t("color"), ink)?.let { ink = it } }.apply {
            icon = Glyph("color") { ink }
        })
        listOf(0x000000, 0xFFFFFF, 0x808080, 0xE53935, 0xFB8C00, 0xFDD835, 0x43A047, 0x00ACC1, 0x1E88E5, 0x8E24AA).forEach { rgb ->
            colors.add(JButton().apply {
                background = Color(rgb); isOpaque = true; isContentAreaFilled = false
                preferredSize = Dimension(28, 28); addActionListener { ink = Color(rgb); this@App.repaint() }
            })
        }
        root.add(top, BorderLayout.NORTH)
        root.add(bar(FlowLayout()).apply { add(side) }, BorderLayout.LINE_START)
        root.add(JScrollPane(canvas), BorderLayout.CENTER)
        root.add(colors, BorderLayout.SOUTH)
        root.applyComponentOrientation(ComponentOrientation.getOrientation(java.util.Locale(if (lang == 3) "ar" else "en")))
        canvas.componentOrientation = ComponentOrientation.LEFT_TO_RIGHT
        contentPane = root
        revalidate(); repaint()
    }

    fun start() {
        val mouse = object : MouseAdapter() {
            fun point(e: MouseEvent) = Point((e.x / zoom).toInt(), (e.y / zoom).toInt())
            override fun mousePressed(e: MouseEvent) {
                if (!SwingUtilities.isLeftMouseButton(e)) return
                val p = point(e)
                val inside = p.x in 0 until img.width && p.y in 0 until img.height
                when (tool) {
                    "pick" -> if (inside) ink = Color(img.getRGB(p.x, p.y))
                    "fill" -> if (inside) flood(p)
                    "text" -> {
                        val s = JOptionPane.showInputDialog(this@App, t("text"))
                        if (!s.isNullOrEmpty()) {
                            snapshot()
                            val g = img.createGraphics()
                            g.color = ink; g.font = Font(Font.SANS_SERIF, Font.PLAIN, 12 + thick * 3)
                            g.drawString(s, p.x, p.y); g.dispose()
                        }
                    }
                    else -> {
                        snapshot(); start = p; end = p
                        if (tool !in shapes) commit()
                    }
                }
                this@App.repaint()
            }
            override fun mouseDragged(e: MouseEvent) {
                if (start == null) return
                end = point(e)
                if (tool !in shapes) { commit(); start = end }
                canvas.repaint()
            }
            override fun mouseReleased(e: MouseEvent) {
                if (!SwingUtilities.isLeftMouseButton(e) || start == null) return
                if (tool in shapes) commit()
                start = null; end = null; canvas.repaint()
            }
        }
        canvas.addMouseListener(mouse); canvas.addMouseMotionListener(mouse)
        val mask = Toolkit.getDefaultToolkit().menuShortcutKeyMaskEx
        fun key(code: Int, action: () -> Unit) {
            rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(code, mask), code)
            rootPane.actionMap.put(code, object : AbstractAction() {
                override fun actionPerformed(e: ActionEvent) = action()
            })
        }
        key(KeyEvent.VK_Z) { history(undo, redo) }
        key(KeyEvent.VK_Y) { history(redo, undo) }
        key(KeyEvent.VK_S) { save() }
        key(KeyEvent.VK_O) { open() }
        key(KeyEvent.VK_N) { if (canDiscard()) reset(blank(1000, 650)) }
        iconImage = BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB).also {
            val g = it.createGraphics(); Glyph("brush") { Color(0x6750A4) }.paintIcon(null, g, 0, 0); g.dispose()
        }
        defaultCloseOperation = DO_NOTHING_ON_CLOSE
        addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) { if (canDiscard()) dispose() }
        })
        build()
        setSize(1100, 760); setLocationRelativeTo(null); isVisible = true
    }
}

fun main() = SwingUtilities.invokeLater { App().start() }
