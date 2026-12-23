package com.litefm

import android.Manifest
import android.app.*
import android.content.Intent
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.*
import android.text.format.Formatter
import android.view.*
import android.webkit.MimeTypeMap
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val root: File = Environment.getExternalStorageDirectory()
    private var dir = root
    private var all = listOf<File>()
    private var shown = listOf<File>()
    private var clip: File? = null
    private var cut = false
    private var hidden = false
    private var busy = false
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var path: TextView
    private lateinit var search: EditText
    private lateinit var paste: Button
    private lateinit var adapter: BaseAdapter
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(state: Bundle?) {
        Ui.apply(this); super.onCreate(state)
        state?.getString("dir")?.let { dir = File(it) }
        state?.getString("clip")?.let { clip = File(it); cut = state.getBoolean("cut") }
        hidden = state?.getBoolean("hidden") ?: false

        path = TextView(this).apply { setPadding(dp(16), dp(8), dp(16), dp(8)); textSize = 13f; setTextColor(Ui.fg(this@MainActivity)) }
        search = EditText(this).apply {
            setHint(R.string.search); isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) = filter()
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val v = old as? TextView ?: TextView(this@MainActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL; textSize = 16f; compoundDrawablePadding = dp(14)
                    setPadding(dp(16), dp(10), dp(16), dp(10)); setTextColor(Ui.fg(this@MainActivity))
                }
                val f = shown[i]
                v.text = if (f.isDirectory) f.name else "${f.name}\n${Formatter.formatShortFileSize(this@MainActivity, f.length())}"
                v.setCompoundDrawablesRelative(FileIcon(f.isDirectory, f.extension, dp(40)), null, null, null)
                return v
            }
        }
        val list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            setOnItemClickListener { _, _, i, _ -> open(shown[i]) }
            setOnItemLongClickListener { _, _, i, _ -> menu(shown[i]); true }
        }
        fun button(text: String, action: () -> Unit) = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            this.text = text; textSize = 18f; setOnClickListener { action() }
        }
        paste = button("📋") { paste() }
        val bar = LinearLayout(this).apply {
            for (b in listOf(button("⬆️") { up() }, button("➕") { newFolder() }, paste,
                button("👁️") { hidden = !hidden; load() }, button("🎨") { Ui.next(this@MainActivity) }))
                addView(b, LinearLayout.LayoutParams(0, dp(56), 1f))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = Ui.bg(this@MainActivity)
            addView(path); addView(search); addView(list, LinearLayout.LayoutParams(-1, 0, 1f)); addView(bar)
        })
        if (state == null) askPermission()
    }

    override fun onSaveInstanceState(o: Bundle) {
        super.onSaveInstanceState(o)
        o.putString("dir", dir.path); o.putString("clip", clip?.path); o.putBoolean("cut", cut); o.putBoolean("hidden", hidden)
    }
    override fun onResume() { super.onResume(); load() }
    override fun onDestroy() { io.shutdown(); super.onDestroy() }

    private fun askPermission() {
        val p = mutableListOf(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 33) p += listOf(Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else p += Manifest.permission.READ_EXTERNAL_STORAGE
        if (Build.VERSION.SDK_INT <= 29) p += Manifest.permission.WRITE_EXTERNAL_STORAGE
        requestPermissions(p.toTypedArray(), 1)
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        load()
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager())
            AlertDialog.Builder(this).setMessage(R.string.all_files)
                .setPositiveButton(android.R.string.ok) { _, _ -> startActivity(Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }
                .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun load() {
        path.text = dir.path
        all = dir.listFiles()?.filter { hidden || !it.isHidden }
            ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })) ?: emptyList()
        paste.isEnabled = clip != null && !busy
        paste.alpha = if (paste.isEnabled) 1f else .3f
        filter()
    }
    private fun filter() {
        shown = all.filter { it.name.contains(search.text, true) }
        adapter.notifyDataSetChanged()
    }
    private fun up() { if (dir != root) { dir = dir.parentFile ?: root; search.setText(""); load() } }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (dir != root) up() else finish() }

    private fun open(f: File) {
        if (f.isDirectory) { dir = f; search.setText(""); load(); return }
        if (f.extension.lowercase() in EditorActivity.TEXT)
            startActivity(Intent(this, EditorActivity::class.java).putExtra("path", f.path))
        else send(f, Intent.ACTION_VIEW)
    }
    private fun send(f: File, action: String) {
        val uri = Uri.Builder().scheme("content").authority("com.litefm.files").path(f.path).build()
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        val i = Intent(action).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (action == Intent.ACTION_SEND) {
            i.setType(type).putExtra(Intent.EXTRA_STREAM, uri)
            i.clipData = android.content.ClipData.newRawUri(f.name, uri)
        } else i.setDataAndType(uri, type)
        try { startActivity(Intent.createChooser(i, f.name)) } catch (e: Exception) { fail() }
    }
    private fun fail() = Toast.makeText(this, R.string.failed, Toast.LENGTH_SHORT).show()

    private fun menu(f: File) {
        val items = mutableListOf(R.string.copy, R.string.move, R.string.rename, R.string.delete)
        if (f.isFile) items.add(R.string.share)
        AlertDialog.Builder(this).setTitle(f.name).setItems(items.map { getString(it) }.toTypedArray()) { _, i ->
            when (items[i]) {
                R.string.copy -> { clip = f; cut = false; load() }
                R.string.move -> { clip = f; cut = true; load() }
                R.string.rename -> ask(R.string.rename, f.name) { n ->
                    val t = File(dir, n); !t.exists() && f.renameTo(t) }
                R.string.delete -> AlertDialog.Builder(this).setTitle(R.string.delete).setMessage(f.name)
                    .setPositiveButton(android.R.string.ok) { _, _ -> work { f.deleteRecursively() } }
                    .setNegativeButton(android.R.string.cancel, null).show()
                R.string.share -> send(f, Intent.ACTION_SEND)
            }
        }.show()
    }
    private fun newFolder() = ask(R.string.new_folder, "") { File(dir, it).mkdir() }
    private fun ask(title: Int, value: String, ok: (String) -> Boolean) {
        val input = EditText(this).apply { setText(value); isSingleLine = true }
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val n = input.text.toString().trim()
                if (n.isEmpty() || n == "." || n == ".." || '/' in n || !ok(n)) fail()
                load()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }
    private fun work(job: () -> Boolean) {
        busy = true; load()
        io.execute {
            val ok = try { job() } catch (e: Exception) { false }
            runOnUiThread { busy = false; if (!ok) fail(); load() }
        }
    }
    private fun paste() {
        val src = clip ?: return
        val dest = dir
        val move = cut
        if (!src.exists() || (dest.canonicalPath + "/").startsWith(src.canonicalPath + "/")) return fail()
        if (move && src.parentFile == dest) { clip = null; load(); return }
        var t = File(dest, src.name)
        var n = 1
        while (t.exists()) t = File(dest, "(${n++}) ${src.name}") // tidak pernah menimpa
        clip = null
        work {
            if (move && src.renameTo(t)) true
            else {
                val ok = src.copyRecursively(t)
                if (ok && move) src.deleteRecursively() else ok
            }
        }
    }
}
