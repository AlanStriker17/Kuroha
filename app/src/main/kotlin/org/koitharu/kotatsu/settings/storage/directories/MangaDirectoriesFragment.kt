package org.koitharu.kotatsu.settings.storage.directories

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.google.android.material.snackbar.Snackbar
import com.hannesdorfmann.adapterdelegates4.AsyncListDifferDelegationAdapter
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.exceptions.resolve.SnackbarErrorObserver
import org.koitharu.kotatsu.core.os.OpenDocumentTreeHelper
import org.koitharu.kotatsu.core.ui.list.OnListItemClickListener
import org.koitharu.kotatsu.core.ui.list.decor.SpacingItemDecoration
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.core.util.ext.roundTopCorners
import org.koitharu.kotatsu.core.util.ext.tryLaunch
import org.koitharu.kotatsu.databinding.FragmentMangaDirectoriesBinding
import org.koitharu.kotatsu.settings.SettingsActivity
import org.koitharu.kotatsu.settings.storage.RequestStorageManagerPermissionContract

@AndroidEntryPoint
class MangaDirectoriesFragment : Fragment(),
	OnListItemClickListener<DirectoryConfigModel>, View.OnClickListener {

	private val viewModel: MangaDirectoriesViewModel by viewModels()
	private var viewBinding: FragmentMangaDirectoriesBinding? = null

	private val pickFileTreeLauncher = OpenDocumentTreeHelper(
		activityResultCaller = this,
		flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
			or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
			or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
	) {
		if (it != null) viewModel.onCustomDirectoryPicked(it)
	}

	private val permissionRequestLauncher = registerForActivityResult(
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			RequestStorageManagerPermissionContract()
		} else {
			ActivityResultContracts.RequestPermission()
		},
	) {
		if (it) {
			viewModel.updateList()
			if (!pickFileTreeLauncher.tryLaunch(null)) {
				viewBinding?.recyclerView?.let { rv ->
					Snackbar.make(rv, R.string.operation_not_supported, Snackbar.LENGTH_SHORT).show()
				}
			}
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		val binding = FragmentMangaDirectoriesBinding.inflate(inflater, container, false)
		viewBinding = binding
		return binding.root
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		val binding = requireNotNull(viewBinding)
		val adapter = AsyncListDifferDelegationAdapter(DirectoryConfigDiffCallback(), directoryConfigAD(this))
		val spacing = resources.getDimensionPixelOffset(R.dimen.list_spacing_large)
		binding.recyclerView.adapter = adapter
		binding.recyclerView.roundTopCorners(resources.getDimension(R.dimen.tile_corner))
		binding.recyclerView.addItemDecoration(SpacingItemDecoration(spacing, withBottomPadding = false))
		binding.fabAdd.setOnClickListener(this)
		ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
			val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			binding.recyclerView.updatePadding(bottom = bars.bottom + spacing * 3)
			binding.fabAdd.updateLayoutParams<ViewGroup.MarginLayoutParams> {
				bottomMargin = resources.getDimensionPixelOffset(R.dimen.margin_normal) + bars.bottom
			}
			insets
		}
		viewModel.items.observe(viewLifecycleOwner) { adapter.items = it }
		viewModel.isLoading.observe(viewLifecycleOwner) { binding.progressBar.isVisible = it }
		viewModel.onError.observeEvent(
			viewLifecycleOwner,
			SnackbarErrorObserver(binding.root, this, null) {
				if (it) viewModel.updateList()
			},
		)
	}

	override fun onResume() {
		super.onResume()
		val title = getString(R.string.local_manga_directories)
		(activity as? SettingsActivity)?.setSectionTitle(title) ?: activity?.setTitle(title)
	}

	override fun onDestroyView() {
		viewBinding = null
		super.onDestroyView()
	}

	override fun onItemClick(item: DirectoryConfigModel, view: View) {
		viewModel.onRemoveClick(item.path)
	}

	override fun onClick(v: View?) {
		if (!permissionRequestLauncher.tryLaunch(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
			viewBinding?.recyclerView?.let { rv ->
				Snackbar.make(rv, R.string.operation_not_supported, Snackbar.LENGTH_SHORT).show()
			}
		}
	}
}
