// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.keyboard_parser.getEmojiDefaultVersions
import helium314.keyboard.keyboard.internal.keyboard_parser.loadEmojiDefaultVersionsAndPopupSpecs
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.SingleDictionaryFacilitator
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.splitOnWhitespace
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Search bar above a suggestion-height, horizontally scrolling emoji result strip. */
internal class InlineEmojiSearchView(context: Context) : LinearLayout(context) {
    private val colors = Settings.getValues().mColors
    private var rowHeight = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height)
    private val pill = LinearLayout(context)
    private val label = QueryLabel(context)
    private val close = TextView(context)
    private val resultAdapter = ResultAdapter()
    private val scroll = RecyclerView(context)
    private var searchJob: Job? = null
    private var requests: Channel<SearchRequest>? = null
    private var latestRequest: SearchRequest? = null
    var onStart: () -> Unit = {}
    var onClose: () -> Unit = {}
    var onSelect: (String) -> Unit = {}
    private var query = ""
    private var matches: List<EmojiMatch> = emptyList()
    val firstMatch get() = matches.firstOrNull()?.emoji

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    init {
        orientation = VERTICAL
        gravity = Gravity.TOP
        pill.orientation = HORIZONTAL
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.setPadding(dp(12), 0, dp(8), 0)
        pill.background = GradientDrawable().apply {
            cornerRadius = dp(if (this@InlineEmojiSearchView.colors.themeStyle == KeyboardTheme.STYLE_OBSIDIAN) 24 else 12).toFloat()
            setColor(this@InlineEmojiSearchView.colors.get(ColorType.EMOJI_SEARCH_BACKGROUND))
        }
        label.setTextColor(colors.get(ColorType.EMOJI_SEARCH_TEXT))
        label.textSize = 16f
        label.gravity = Gravity.CENTER_VERTICAL
        label.isSingleLine = true
        label.ellipsize = TextUtils.TruncateAt.START
        context.getDrawable(R.drawable.sym_keyboard_search_rounded)?.mutate()?.let {
            it.setTint(colors.get(ColorType.EMOJI_SEARCH_TEXT))
            it.setBounds(0, 0, dp(19), dp(19))
            label.setCompoundDrawablesRelative(it, null, null, null)
            label.compoundDrawablePadding = dp(8)
        }
        pill.addView(label, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        close.text = "×"
        close.textSize = 24f
        close.gravity = Gravity.CENTER
        close.setTextColor(colors.get(ColorType.EMOJI_SEARCH_TEXT))
        close.contentDescription = context.getString(android.R.string.cancel)
        pill.addView(close, LayoutParams(dp(28), LayoutParams.MATCH_PARENT))
        close.setOnClickListener { onClose() }
        label.setOnClickListener { onStart() }
        pill.setOnClickListener { onStart() }
        addView(pill, LayoutParams(LayoutParams.MATCH_PARENT, (rowHeight - dp(8)).coerceAtLeast(1)).apply {
            setMargins(dp(10), dp(4), dp(10), dp(4))
        })
        scroll.isHorizontalScrollBarEnabled = false
        scroll.clipToPadding = false
        scroll.setPadding(dp(4), 0, dp(4), 0)
        scroll.layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
        scroll.adapter = resultAdapter
        scroll.itemAnimator = null
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, rowHeight))
        render(false)
    }

    fun setRowHeight(height: Int) {
        if (rowHeight == height) return
        rowHeight = height
        pill.updateLayoutParams<LayoutParams> { this.height = (rowHeight - dp(8)).coerceAtLeast(1) }
        scroll.updateLayoutParams<LayoutParams> { this.height = rowHeight }
    }

    fun start(fromPalette: Boolean, keyboard: Keyboard) {
        Log.d(TAG, "Starting the emoji search session")
        query = ""
        val requests = Channel<SearchRequest>(Channel.CONFLATED)
        this.requests = requests
        val locale = RichInputMethodManager.getInstance().currentSubtype.locale
        val secondaryLocales = Settings.getValues().mSecondaryLocales.toList()
        loadEmojiDefaultVersionsAndPopupSpecs(context)
        val defaultVersions = getEmojiDefaultVersions()
        searchJob = CoroutineScope(searchDispatcher).launch {
            val dictionary = lazy(LazyThreadSafetyMode.NONE) {
                DictionaryFactory.createEmojiDictionaryCollection(context, locale, secondaryLocales)?.let(::SingleDictionaryFacilitator)
            }
            try {
                for (request in requests) {
                    if (request.query.isBlank()) continue
                    val results = try {
                        search(request.query, keyboard, dictionary, defaultVersions)
                    } catch (e: IOException) {
                        Log.e(TAG, "Could not read emoji search assets", e)
                        emptyList()
                    }
                    withContext(Dispatchers.Main.immediate) {
                        if (request === latestRequest) showMatches(results)
                    }
                }
            } finally {
                if (dictionary.isInitialized()) dictionary.value?.closeDictionaries()
                Log.d(TAG, "Emoji search worker stopped")
            }
        }
        render(true)

        // The docked keyboard is bottom-anchored, so expanding the strip moves its first row up.
        val slide = fromPalette && !Settings.getValues().mIsFloatingKeyboard
        pill.translationY = if (slide) rowHeight.toFloat() else 0f
        scroll.alpha = 0f
        doOnPreDraw {
            if (close.isVisible) {
                val easing = AnimationUtils.loadInterpolator(context, android.R.interpolator.fast_out_slow_in)
                pill.animate().translationY(0f).setDuration(220).setInterpolator(easing).start()
                scroll.animate().alpha(1f).setStartDelay(95).setDuration(125).setInterpolator(easing).start()
            }
        }
        Log.d(TAG, "Emoji search session is ready for input")
    }

    fun stop() {
        pill.animate().cancel()
        scroll.animate().cancel()
        pill.translationY = 0f
        scroll.alpha = 1f
        latestRequest = null
        requests?.cancel()
        requests = null
        searchJob?.cancel()
        searchJob = null
        query = ""
        showMatches(emptyList())
        render(false)
    }

    fun append(text: String) {
        query += text
        submitQuery()
    }

    fun delete() {
        if (query.isNotEmpty()) {
            query = query.substring(0, query.offsetByCodePoints(query.length, -1))
            submitQuery()
        }
    }

    private fun submitQuery() {
        val request = SearchRequest(query)
        latestRequest = request
        label.updateQuery(query, active = true)
        showMatches(emptyList())
        requests?.trySend(request)
    }

    private fun search(query: String, keyboard: Keyboard, dictionary: Lazy<SingleDictionaryFacilitator?>,
                       defaultVersions: Map<String, String>): List<EmojiMatch> {
        Log.d(TAG, "Looking up emoji search results")
        val offline = OfflineEmojiSearch.search(context, query)
        val localized = try {
            dictionary.value?.getSuggestions(query.splitOnWhitespace(), keyboard)
                ?.filter { it.isEmoji }?.map { it.word }.orEmpty()
        } catch (e: RuntimeException) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Localized emoji lookup failed", e)
            emptyList()
        }
        val matches = (localized + offline).map { defaultVersions[it] ?: it }.distinct()
            .filterNot { SupportedEmojis.isUnsupported(it) }
            .map { EmojiMatch(it, OfflineEmojiSearch.description(context, it) ?: it) }
        Log.d(TAG, "Emoji lookup finished with ${matches.size} results")
        return matches
    }

    private fun render(active: Boolean) {
        label.updateQuery(query, active)
        close.visibility = if (active) View.VISIBLE else View.GONE
        // Reserve the results row for the entire search session, even before typing.
        scroll.visibility = if (active) View.VISIBLE else View.GONE
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun showMatches(results: List<EmojiMatch>) {
        if (matches.isEmpty() && results.isEmpty()) return
        matches = results
        resultAdapter.notifyDataSetChanged()
        scroll.scrollToPosition(0)
    }

    private class SearchRequest(val query: String)
    private data class EmojiMatch(val emoji: String, val description: String)
    private class ResultHolder(val label: TextView) : RecyclerView.ViewHolder(label)

    private class QueryLabel(context: Context) : TextView(context) {
        private val caretPaint = Paint()
        private val caretWidth = resources.displayMetrics.density.coerceAtLeast(1f)
        private var caretOffset = -1
        private var blinkStart = 0L

        fun updateQuery(query: String, active: Boolean) {
            Log.d(TAG, "Updating the emoji query caret (active=$active)")
            text = query.ifEmpty { context.getString(R.string.emoji_search_title) }
            caretOffset = if (active) query.length else -1
            blinkStart = SystemClock.uptimeMillis()
            invalidate()
            Log.d(TAG, "Emoji query caret redraw scheduled")
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val line = layout ?: return
            if (caretOffset < 0 || !isShown || windowVisibility != View.VISIBLE) return
            val elapsed = SystemClock.uptimeMillis() - blinkStart
            if ((elapsed / BLINK_INTERVAL_MS) % 2 == 0L) {
                val edge = compoundPaddingLeft + line.getPrimaryHorizontal(caretOffset)
                val x = if (caretOffset == 0 && line.getParagraphDirection(0) > 0) edge - caretWidth else edge
                val right = (scrollX + width - compoundPaddingRight - caretWidth).coerceAtLeast(0f)
                val left = x.coerceIn(scrollX.toFloat().coerceAtMost(right), right)
                val top = (totalPaddingTop + line.getLineTop(0)).toFloat()
                val bottom = (totalPaddingTop + line.getLineBottom(0)).toFloat()
                caretPaint.color = currentTextColor
                canvas.drawRect(left, top, left + caretWidth, bottom, caretPaint)
            }
            postInvalidateDelayed(BLINK_INTERVAL_MS - elapsed % BLINK_INTERVAL_MS)
        }
    }

    private inner class ResultAdapter : RecyclerView.Adapter<ResultHolder>() {
        override fun getItemCount() = matches.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ResultHolder {
            val view = TextView(parent.context).apply {
                textSize = 25f
                gravity = Gravity.CENTER
                layoutParams = RecyclerView.LayoutParams(dp(44), RecyclerView.LayoutParams.MATCH_PARENT)
            }
            return ResultHolder(view).also { holder ->
                view.setOnClickListener {
                    matches.getOrNull(holder.bindingAdapterPosition)?.let { onSelect(it.emoji) }
                }
            }
        }

        override fun onBindViewHolder(holder: ResultHolder, position: Int) {
            val result = matches[position]
            holder.label.text = result.emoji
            holder.label.contentDescription = result.description
        }
    }

    companion object {
        private const val TAG = "InlineEmojiSearchView"
        private const val BLINK_INTERVAL_MS = 500L
        @OptIn(ExperimentalCoroutinesApi::class)
        private val searchDispatcher = Dispatchers.IO.limitedParallelism(1)
    }
}
