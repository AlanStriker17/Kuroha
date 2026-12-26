package org.koitharu.kotatsu.list.ui.adapter

import androidx.core.view.isVisible
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.core.ui.list.AdapterDelegateClickListenerAdapter
import org.koitharu.kotatsu.core.ui.list.OnListItemClickListener
import org.koitharu.kotatsu.core.util.ext.setTooltipCompat
import org.koitharu.kotatsu.core.util.ext.textAndVisible
import org.koitharu.kotatsu.databinding.ItemMangaListBinding
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.MangaCompactListModel
import org.koitharu.kotatsu.list.ui.model.MangaListModel

fun mangaListItemAD(
	clickListener: OnListItemClickListener<MangaListModel>,
	titleClickListener: OnListItemClickListener<MangaListModel>? = null,
) = adapterDelegateViewBinding<MangaCompactListModel, ListModel, ItemMangaListBinding>(
	{ inflater, parent -> ItemMangaListBinding.inflate(inflater, parent, false) },
) {

	AdapterDelegateClickListenerAdapter(this, clickListener).attach(itemView)
	if (titleClickListener != null) {
		binding.textViewTitle.attachTitleClickToRead(itemView) { view ->
			titleClickListener.onItemClick(item, view)
		}
	}

	// The list can be snapshotted by a transition; keep covers software-backed.
	binding.imageViewCover.allowHardware = false

	var lastTooltipId = Long.MIN_VALUE
	var lastItem: MangaCompactListModel? = null

	bind { payloads ->
		val prev = lastItem
		lastItem = item
		if (lastTooltipId != item.id || payloads.isEmpty()) {
			lastTooltipId = item.id
			itemView.setTooltipCompat(item.getSummary(context))
		}
		if (prev == null || prev.title != item.title) {
			binding.textViewTitle.text = item.title
		}
		if (prev == null || prev.subtitle != item.subtitle) {
			binding.textViewSubtitle.textAndVisible = item.subtitle
		}
		if (prev == null || prev.isPinned != item.isPinned) {
			binding.imageViewPin.isVisible = item.isPinned
		}
		if (prev == null || prev.coverUrl != item.coverUrl || prev.manga != item.manga) {
			binding.imageViewCover.setImageAsync(item.coverUrl, item.manga)
		}
		if (prev == null || prev.counter != item.counter) {
			binding.badge.number = item.counter
			binding.badge.isVisible = item.counter > 0
		}
	}
}
