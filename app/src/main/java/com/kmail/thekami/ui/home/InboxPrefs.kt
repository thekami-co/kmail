package com.kmail.thekami.ui.home

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What a swipe on a message does. NONE turns that direction off. */
enum class SwipeAction { ARCHIVE, DELETE, STAR, READ, NONE }

/**
 * Inbox choices that belong to the person using the app, kept on this device.
 * Read them from anywhere with InboxPrefs.get(context).
 */
class InboxPrefs private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("inbox_prefs", Context.MODE_PRIVATE)

    private val _showPhotos = MutableStateFlow(prefs.getBoolean(KEY_PHOTOS, DEFAULT_PHOTOS))
    private val _swipeRight = MutableStateFlow(read(KEY_RIGHT, SwipeAction.ARCHIVE))
    private val _swipeLeft = MutableStateFlow(read(KEY_LEFT, SwipeAction.DELETE))
    private val _sortOrder = MutableStateFlow(persistedSortOrder(prefs.getString(KEY_SORT, null)))
    private val _listFilter = MutableStateFlow(persistedListFilter(prefs.getString(KEY_FILTER, null)))

    /** Show sender pictures from Gravatar; company domains may be sent to Google's favicon service as a fallback. */
    val showPhotos: StateFlow<Boolean> = _showPhotos
    val swipeRight: StateFlow<SwipeAction> = _swipeRight
    val swipeLeft: StateFlow<SwipeAction> = _swipeLeft
    val sortOrder: StateFlow<SortOrder> = _sortOrder
    val listFilter: StateFlow<ListFilter> = _listFilter

    fun setShowPhotos(value: Boolean) {
        prefs.edit().putBoolean(KEY_PHOTOS, value).apply()
        _showPhotos.value = value
    }

    fun setSwipeRight(action: SwipeAction) {
        prefs.edit().putString(KEY_RIGHT, action.name).apply()
        _swipeRight.value = action
    }

    fun setSwipeLeft(action: SwipeAction) {
        prefs.edit().putString(KEY_LEFT, action.name).apply()
        _swipeLeft.value = action
    }

    fun setSortOrder(order: SortOrder) {
        prefs.edit().putString(KEY_SORT, order.name).apply()
        _sortOrder.value = order
    }

    fun setListFilter(filter: ListFilter) {
        prefs.edit().putString(KEY_FILTER, filter.name).apply()
        _listFilter.value = filter
    }

    private fun read(key: String, default: SwipeAction): SwipeAction =
        runCatching { SwipeAction.valueOf(prefs.getString(key, null).orEmpty()) }.getOrDefault(default)

    companion object {
        private const val KEY_PHOTOS = "show_photos"
        private const val KEY_RIGHT = "swipe_right"
        private const val KEY_LEFT = "swipe_left"
        private const val KEY_SORT = "list_sort"
        private const val KEY_FILTER = "list_filter"

        /**
         * Photos request gravatar.com with a hash of the sender's address. On a miss the sender's
         * company domain goes to Google's favicon service. Set false to start with them off.
         */
        const val DEFAULT_PHOTOS = true

        @Volatile
        private var instance: InboxPrefs? = null

        fun get(context: Context): InboxPrefs =
            instance ?: synchronized(this) {
                instance ?: InboxPrefs(context.applicationContext).also { instance = it }
            }
    }
}
