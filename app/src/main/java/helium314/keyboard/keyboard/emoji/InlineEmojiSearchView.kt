// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.internal.keyboard_parser.getEmojiDefaultVersion
import helium314.keyboard.keyboard.internal.keyboard_parser.loadEmojiDefaultVersionsAndPopupSpecs
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SingleDictionaryFacilitator
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.splitOnWhitespace
import helium314.keyboard.latin.settings.Settings

/** Search bar above a suggestion-height, horizontally scrolling emoji result strip. */
internal class InlineEmojiSearchView(context: Context) : LinearLayout(context) {
    private val colors = Settings.getValues().mColors
    private val rowHeight = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height)
    private val pill = LinearLayout(context)
    private val label = TextView(context)
    private val close = TextView(context)
    private val results = LinearLayout(context)
    private val scroll = HorizontalScrollView(context)
    private var dictionary: Lazy<SingleDictionaryFacilitator?>? = null
    var onStart: () -> Unit = {}
    var onClose: () -> Unit = {}
    var onSelect: (String) -> Unit = {}
    var query = ""
        private set
    var matches: List<String> = emptyList()
        private set

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    init {
        orientation = VERTICAL
        gravity = Gravity.TOP
        pill.orientation = HORIZONTAL
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.setPadding(dp(12), 0, dp(8), 0)
        pill.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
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
        results.orientation = HORIZONTAL
        results.gravity = Gravity.CENTER_VERTICAL
        scroll.addView(results, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, rowHeight))
        render(false)
    }

    fun start(fromPalette: Boolean) {
        query = ""
        matches = emptyList()
        dictionary = lazy(LazyThreadSafetyMode.NONE) {
            loadEmojiDefaultVersionsAndPopupSpecs(context)
            EmojiSearchActivity.createEmojiDictFacilitatorForCurrentSettings(context)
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
    }

    fun stop() {
        pill.animate().cancel()
        scroll.animate().cancel()
        pill.translationY = 0f
        scroll.alpha = 1f
        dictionary?.takeIf { it.isInitialized() }?.value?.closeDictionaries()
        dictionary = null
        query = ""
        matches = emptyList()
        render(false)
    }

    fun append(text: String) {
        query += text
        search()
    }

    fun delete() {
        if (query.isNotEmpty()) {
            query = query.substring(0, query.offsetByCodePoints(query.length, -1))
            search()
        }
    }

    private fun search() {
        val offline = OfflineEmojiSearch.search(context, query)
        val localized = dictionary?.takeIf { query.isNotBlank() }?.value?.getSuggestions(query.splitOnWhitespace())
            ?.filter { it.isEmoji }?.map { it.word }.orEmpty()
        matches = (localized + offline).map { getEmojiDefaultVersion(it) }.distinct()
            .filterNot { SupportedEmojis.isUnsupported(it) }
        render(true)
    }

    private fun render(active: Boolean) {
        label.text = query.ifEmpty { context.getString(R.string.emoji_search_title) }
        close.visibility = if (active) View.VISIBLE else View.GONE
        // Reserve the results row for the entire search session, even before typing.
        scroll.visibility = if (active) View.VISIBLE else View.GONE
        results.removeAllViews()
        // Each result takes a full-height touch target in the suggestion strip.
        matches.forEach { emoji ->
            val view = TextView(context).apply {
                text = emoji
                textSize = 25f
                gravity = Gravity.CENTER
                contentDescription = OfflineEmojiSearch.description(context, emoji) ?: emoji
                setOnClickListener { onSelect(emoji) }
            }
            results.addView(view, LayoutParams(dp(44), LayoutParams.MATCH_PARENT))
        }
        scroll.scrollTo(0, 0)
    }
}
