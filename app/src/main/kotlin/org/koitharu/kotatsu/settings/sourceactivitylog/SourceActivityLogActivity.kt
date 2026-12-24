package org.koitharu.kotatsu.settings.sourceactivitylog

import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.BaseActivity
import org.koitharu.kotatsu.core.ui.BaseListAdapter
import org.koitharu.kotatsu.core.util.ext.consumeAllSystemBarsInsets
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.systemBarsInsets
import org.koitharu.kotatsu.databinding.ActivitySourceActivityLogBinding
import org.koitharu.kotatsu.list.ui.adapter.ListItemType
import org.koitharu.kotatsu.list.ui.adapter.TypedListSpacingDecoration

@AndroidEntryPoint
class SourceActivityLogActivity : BaseActivity<ActivitySourceActivityLogBinding>() {

	private val viewModel by viewModels<SourceActivityLogViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(ActivitySourceActivityLogBinding.inflate(layoutInflater))
		setDisplayHomeAsUp(isEnabled = true, showUpAsClose = false)
		setTitle(getString(R.string.source_activity_log_view))

		val listAdapter = BaseListAdapter<SourceActivityLogItem>()
			.addDelegate(ListItemType.FEED, sourceActivityLogAD())
		viewBinding.recyclerView.adapter = listAdapter
		viewBinding.recyclerView.addItemDecoration(TypedListSpacingDecoration(context, false))
		viewModel.entries.observe(this, listAdapter)

		listAdapter.registerAdapterDataObserver(object : androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
			override fun onChanged() {
				viewBinding.textViewEmpty.visibility = if (listAdapter.itemCount == 0) View.VISIBLE else View.GONE
			}
		})
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val barsInsets = insets.systemBarsInsets
		viewBinding.recyclerView.updatePadding(
			left = barsInsets.left,
			right = barsInsets.right,
			bottom = barsInsets.bottom,
		)
		viewBinding.appbar.updatePadding(
			left = barsInsets.left,
			right = barsInsets.right,
			top = barsInsets.top,
		)
		return consumeAllSystemBarsInsets(v, insets)
	}
}
