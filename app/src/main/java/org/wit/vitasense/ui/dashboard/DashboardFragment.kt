package org.wit.vitasense.ui.dashboard

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.viewpager2.widget.ViewPager2
import kotlinx.coroutines.launch
import org.wit.vitasense.R
import org.wit.vitasense.VitaSenseApplication
import org.wit.vitasense.databinding.FragmentDashboardBinding
import org.wit.vitasense.ui.common.VitaSenseViewModelFactory
import org.wit.vitasense.ui.common.markdown.MarkdownTextRenderer
import org.wit.vitasense.ui.navigation.BottomTabDestination
import org.wit.vitasense.ui.navigation.TopLevelNavigator
import org.wit.vitasense.ui.theme.ThemeAttrColorResolver

class DashboardFragment : Fragment() {
    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!

    private lateinit var trendPagerAdapter: DashboardTrendPagerAdapter
    private var trendPageChangeCallback: ViewPager2.OnPageChangeCallback? = null

    private val viewModel: DashboardViewModel by viewModels {
        VitaSenseViewModelFactory((requireActivity().application as VitaSenseApplication).appContainer)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)

        trendPagerAdapter = DashboardTrendPagerAdapter()
        binding.trendPager.adapter = trendPagerAdapter
        trendPageChangeCallback =
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    super.onPageSelected(position)
                    renderTrendDots(
                        count = trendPagerAdapter.itemCount,
                        selected = position,
                        visible = trendPagerAdapter.itemCount > 1,
                    )
                }
            }
        binding.trendPager.registerOnPageChangeCallback(trendPageChangeCallback!!)

        org.wit.vitasense.ui.daily.dailyTools(binding.toolsRow) { findNavController().navigate(it) }
        binding.calmButton.setOnClickListener { findNavController().navigate(R.id.calmFragment) }
        binding.healthCard.setOnClickListener { findNavController().navigate(R.id.healthDataFragment) }
        binding.quickMoodButton.setOnClickListener {
            navigateToBottomDestination(BottomTabDestination.MOOD)
        }
        binding.familySummaryCard.setOnClickListener {
            findNavController().navigate(R.id.familyFragment)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    val scored = state.totalScore != "--"
                    val date = if (state.todayLabel.isBlank()) "" else " · ${state.todayLabel}"
                    binding.scoreLabelText.text = (if (state.sample) "Sample" else if (scored) "Assessment" else "Health data") + date + "  ›"
                    binding.scoreValueText.textSize = if (scored) 40f else 22f
                    binding.scoreValueText.text = if (scored) state.totalScore else state.summary.ifBlank { "Add readings" }
                    binding.trendCard.visibility = if (state.showTrendDots) View.VISIBLE else View.GONE
                    binding.homeAuthAvatarText.text = if (state.isSignedIn) state.authInitial else "V"
                    binding.homeAuthStatusText.text = if (state.isSignedIn) state.authPrompt else "Sign in"
                    binding.homeAuthEntry.setOnClickListener {
                        if (state.isSignedIn) {
                            navigateToBottomDestination(BottomTabDestination.PROFILE)
                        } else {
                            findNavController().navigate(R.id.authFragment)
                        }
                    }
                    trendPagerAdapter.submitPages(state.trendPages)
                    binding.trendPager.isUserInputEnabled = state.trendPages.size > 1

                    val safeIndex =
                        binding.trendPager.currentItem.coerceAtMost(
                            state.trendPages.lastIndex.coerceAtLeast(0),
                        )
                    if (binding.trendPager.currentItem != safeIndex) {
                        binding.trendPager.setCurrentItem(safeIndex, false)
                    }

                    renderTrendDots(
                        count = state.trendPages.size,
                        selected = safeIndex,
                        visible = state.showTrendDots,
                    )
                    binding.familySummaryCard.visibility = if (state.family.visible) View.VISIBLE else View.GONE
                    binding.familySummaryText.text = state.family.summaryText
                    renderAiAdvice(state.aiAdvice)
                }
            }
        }
    }

    override fun onDestroyView() {
        trendPageChangeCallback?.let { binding.trendPager.unregisterOnPageChangeCallback(it) }
        trendPageChangeCallback = null
        binding.trendPager.adapter = null
        super.onDestroyView()
        _binding = null
    }

    private fun renderTrendDots(
        count: Int,
        selected: Int,
        visible: Boolean,
    ) {
        binding.trendIndicatorContainer.removeAllViews()
        binding.trendIndicatorContainer.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) {
            return
        }

        repeat(count) { index ->
            val dotColor =
                if (index == selected) {
                    ThemeAttrColorResolver.color(requireContext(), R.attr.vsColorPrimaryStrong)
                } else {
                    ThemeAttrColorResolver.color(requireContext(), com.google.android.material.R.attr.colorOutline)
                }
            val dot =
                View(requireContext()).apply {
                    layoutParams =
                        ViewGroup.MarginLayoutParams(dp(8), dp(8)).apply {
                            marginEnd = if (index == count - 1) 0 else dp(8)
                        }
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(dotColor)
                        }
                }
            binding.trendIndicatorContainer.addView(dot)
        }
    }

    private fun dp(value: Int): Int = (value * requireContext().resources.displayMetrics.density).toInt()

    private fun renderAiAdvice(ai: DashboardAiAdviceState) {
        binding.aiAdviceStatusText.text = ai.errorText ?: ai.statusText
        binding.aiAdviceStatusText.visibility = if (ai.errorText == null && !ai.showProgress) View.GONE else View.VISIBLE
        val markdownText =
            buildString {
                if (ai.summary.isNotBlank()) {
                    append(ai.summary.trim())
                }
                if (ai.recommendations.isNotEmpty()) {
                    if (isNotBlank()) append("\n\n")
                    ai.recommendations.forEach { recommendation ->
                        append("- ").append(recommendation.trim()).append("\n")
                    }
                }
                if (ai.riskNote.isNotBlank()) {
                    if (isNotBlank()) append("\n\n")
                    append(ai.riskNote.trim())
                }
                if (ai.disclaimer.isNotBlank()) {
                    if (isNotBlank()) append("\n\n")
                    append(ai.disclaimer.trim())
                }
            }.trim()
        binding.aiAdviceSummaryText.text =
            if (markdownText.isBlank()) {
                ""
            } else {
                MarkdownTextRenderer.render(markdownText)
            }
        binding.aiAdviceSummaryText.visibility = if (markdownText.isBlank()) View.GONE else View.VISIBLE
        binding.aiAdviceProgress.visibility = if (ai.showProgress) View.VISIBLE else View.GONE
        binding.aiAdviceActionButton.text = ai.actionText
        binding.aiAdviceActionButton.isEnabled = ai.canGenerate || ai.shouldOpenSettings
        binding.aiAdviceActionButton.setOnClickListener {
            if (ai.shouldOpenSettings) {
                findNavController().navigate(R.id.settingsFragment)
            } else {
                com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Share the latest health summary?")
                    .setMessage("Send sleep, heart rate, estimated HRV and assessment to your AI provider via VitaSense.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Send") { _, _ -> viewModel.generateAiAdvice() }.show()
            }
        }
    }

    private fun navigateToBottomDestination(destination: BottomTabDestination) {
        (requireActivity() as TopLevelNavigator).navigateToBottomDestination(destination)
    }
}
