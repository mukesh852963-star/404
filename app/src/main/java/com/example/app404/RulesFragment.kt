package com.example.app404

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class RulesFragment : Fragment() {

    private val prefs by lazy { RulesPrefs.create(requireContext()) }

    data class AreaRuleItem(var name: String, var enabled: Boolean)

    private fun loadAreaItems(raw: String): MutableList<AreaRuleItem> {
        val list = mutableListOf<AreaRuleItem>()
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return list
        if (trimmed.startsWith("[")) {
            try {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val n = obj.optString("name", "").trim()
                    if (n.isNotEmpty()) list.add(AreaRuleItem(n, obj.optBoolean("enabled", true)))
                }
                return list
            } catch (_: Throwable) { }
        }
        trimmed.split(",", "\n", ";").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
            list.add(AreaRuleItem(it, true))
        }
        return list
    }

    private fun serializeAreaItems(items: List<AreaRuleItem>): String {
        val arr = JSONArray()
        for (item in items) {
            if (item.name.trim().isNotEmpty()) {
                arr.put(JSONObject().apply {
                    put("name", item.name.trim())
                    put("enabled", item.enabled)
                })
            }
        }
        return arr.toString()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(Color.parseColor("#080D17"))
            isFillViewport = true
        }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 64)
        }
        scroll.addView(root)

        fun styleCard(card: LinearLayout, active: Boolean) {
            card.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (active) "#16263B" else "#0D131F"))
                cornerRadius = 26f
                setStroke(2, Color.parseColor(if (active) "#38BDF8" else "#1E293B"))
            }
        }

        fun sectionCard(title: String, initiallyActive: Boolean = true): LinearLayout {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 24, 28, 24)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 24 }
            }
            styleCard(card, initiallyActive)
            val header = TextView(ctx).apply {
                text = title
                setTextColor(Color.parseColor(if (initiallyActive) "#38BDF8" else "#64748B"))
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 0, 0, 14)
            }
            card.addView(header)
            root.addView(card)
            return card
        }

        fun addToggle(parent: LinearLayout, label: String, initial: Boolean, onChange: (Boolean) -> Unit): SwitchMaterial {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(20, 12, 20, 12)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (initial) "#132A42" else "#0B101B"))
                    cornerRadius = 18f
                    setStroke(2, Color.parseColor(if (initial) "#0EA5E9" else "#1E293B"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
            }
            val tv = TextView(ctx).apply {
                text = label
                setTextColor(Color.parseColor(if (initial) "#F8FAFC" else "#64748B"))
                textSize = 13.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val sw = SwitchMaterial(ctx).apply {
                isChecked = initial
                setOnCheckedChangeListener { _, checked ->
                    row.background = GradientDrawable().apply {
                        setColor(Color.parseColor(if (checked) "#132A42" else "#0B101B"))
                        cornerRadius = 18f
                        setStroke(2, Color.parseColor(if (checked) "#0EA5E9" else "#1E293B"))
                    }
                    tv.setTextColor(Color.parseColor(if (checked) "#F8FAFC" else "#64748B"))
                    onChange(checked)
                }
            }
            row.addView(tv)
            row.addView(sw)
            parent.addView(row)
            return sw
        }

        fun addSliderWithInput(
            parent: LinearLayout,
            title: String,
            unit: String,
            minVal: Float,
            maxVal: Float,
            step: Float,
            initial: Float
        ): Slider {
            val headerRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 10, 0, 4)
            }
            val tv = TextView(ctx).apply {
                text = title
                setTextColor(Color.parseColor("#E2E8F0"))
                textSize = 13.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            fun fmtVal(v: Float): String = if (step >= 1f) String.format(Locale.US, "%.0f", v) else String.format(Locale.US, "%.1f", v)
            val valuePill = TextView(ctx).apply {
                text = "${String.format(Locale.US, "%.1f", initial)} $unit"
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(22, 10, 22, 10)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0B1324"))
                    cornerRadius = 16f
                    setStroke(2, Color.parseColor("#38BDF8"))
                }
            }
            headerRow.addView(tv)
            headerRow.addView(valuePill)

            val slider = Slider(ctx).apply {
                valueFrom = minVal
                valueTo = maxVal
                stepSize = step
                value = initial.coerceIn(minVal, maxVal)
                addOnChangeListener { _, value, _ ->
                    valuePill.text = "${fmtVal(value)} $unit"
                }
            }

            valuePill.setOnClickListener {
                val input = EditText(ctx).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    setText(fmtVal(slider.value))
                    setSelection(text.length)
                }
                AlertDialog.Builder(ctx)
                    .setTitle("$title ($unit)")
                    .setView(input)
                    .setPositiveButton("OK") { _, _ ->
                        val typed = input.text.toString().trim().toFloatOrNull()
                        if (typed != null) {
                            val clamped = typed.coerceIn(minVal, maxVal)
                            val snapped = if (step > 0f) {
                                val steps = Math.round((clamped - minVal) / step)
                                (minVal + steps * step).coerceIn(minVal, maxVal)
                            } else clamped
                            slider.value = snapped
                            valuePill.text = "${fmtVal(snapped)} $unit"
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }

            parent.addView(headerRow)
            parent.addView(slider)
            return slider
        }

        // Collapsible Area Section with independent ON/OFF switch + View More / Hide arrow
        fun addCollapsibleAreaSection(
            parent: LinearLayout,
            title: String,
            hintText: String,
            initiallyEnabled: Boolean,
            initialRaw: String
        ): Pair<SwitchMaterial, MutableList<AreaRuleItem>> {
            val items = loadAreaItems(initialRaw)
            var isExpanded = false

            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(22, 18, 22, 18)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (initiallyEnabled) "#112236" else "#0A0F1A"))
                    cornerRadius = 22f
                    setStroke(2, Color.parseColor(if (initiallyEnabled) "#0EA5E9" else "#1E293B"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 8; bottomMargin = 14 }
            }

            val topHeader = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 10)
            }
            val lbl = TextView(ctx).apply {
                text = title
                setTextColor(Color.parseColor(if (initiallyEnabled) "#38BDF8" else "#64748B"))
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val swSection = SwitchMaterial(ctx).apply {
                isChecked = initiallyEnabled
            }
            topHeader.addView(lbl)
            topHeader.addView(swSection)
            box.addView(topHeader)

            val inputRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val et = EditText(ctx).apply {
                hint = hintText
                setTextColor(Color.WHITE)
                setHintTextColor(Color.parseColor("#64748B"))
                textSize = 13f
                isSingleLine = true
                setPadding(20, 14, 20, 14)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0D1526"))
                    cornerRadius = 14f
                    setStroke(2, Color.parseColor("#475569"))
                }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 }
            }
            val btnAdd = Button(ctx).apply {
                text = "+ ADD"
                setTextColor(Color.WHITE)
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0284C7"))
                    cornerRadius = 14f
                }
            }
            inputRow.addView(et)
            inputRow.addView(btnAdd)
            box.addView(inputRow)

            // Corner/Header Expand-Collapse Arrow Bar ("View More ▼" / "Hide ▲")
            val toggleArrowBar = TextView(ctx).apply {
                setTextColor(Color.parseColor("#93C5FD"))
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.END
                setPadding(8, 12, 8, 4)
            }
            box.addView(toggleArrowBar)

            val listContainer = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
            }
            box.addView(listContainer)

            fun updateArrowLabel() {
                val activeCount = items.count { it.enabled }
                val arrow = if (isExpanded) "▲ Hide" else "▼ View More"
                toggleArrowBar.text = "Areas: $activeCount/${items.size} ON   $arrow"
                listContainer.visibility = if (isExpanded && items.isNotEmpty()) View.VISIBLE else View.GONE
            }

            fun renderList() {
                listContainer.removeAllViews()
                for (i in items.indices) {
                    val item = items[i]
                    val itemRow = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(16, 8, 12, 8)
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor(if (item.enabled) "#142D46" else "#090E18"))
                            cornerRadius = 14f
                            setStroke(1, Color.parseColor(if (item.enabled) "#38BDF8" else "#1E293B"))
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = 8 }
                    }
                    val nameTv = TextView(ctx).apply {
                        text = item.name
                        setTextColor(Color.parseColor(if (item.enabled) "#F8FAFC" else "#64748B"))
                        textSize = 13f
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val swItem = SwitchMaterial(ctx).apply {
                        isChecked = item.enabled
                        setOnCheckedChangeListener { _, checked ->
                            item.enabled = checked
                            renderList()
                        }
                    }
                    val delBtn = TextView(ctx).apply {
                        text = " ✕ "
                        setTextColor(Color.parseColor("#F87171"))
                        textSize = 15f
                        setTypeface(null, Typeface.BOLD)
                        setPadding(16, 8, 12, 8)
                        setOnClickListener {
                            items.removeAt(i)
                            renderList()
                        }
                    }
                    itemRow.addView(nameTv)
                    itemRow.addView(swItem)
                    itemRow.addView(delBtn)
                    listContainer.addView(itemRow)
                }
                updateArrowLabel()
            }

            toggleArrowBar.setOnClickListener {
                isExpanded = !isExpanded
                updateArrowLabel()
            }

            swSection.setOnCheckedChangeListener { _, checked ->
                box.background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (checked) "#112236" else "#0A0F1A"))
                    cornerRadius = 22f
                    setStroke(2, Color.parseColor(if (checked) "#0EA5E9" else "#1E293B"))
                }
                lbl.setTextColor(Color.parseColor(if (checked) "#38BDF8" else "#64748B"))
            }

            btnAdd.setOnClickListener {
                val rawText = et.text.toString().trim()
                if (rawText.isNotEmpty()) {
                    rawText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
                        if (items.none { it.name.equals(part, ignoreCase = true) }) {
                            items.add(AreaRuleItem(part, true))
                        }
                    }
                    et.setText("")
                    isExpanded = true
                    renderList()
                }
            }

            renderList()
            parent.addView(box)
            return Pair(swSection, items)
        }

        // 1. Booking Type Filter
        val cardTypes = sectionCard("1. Booking Type Filter", true)
        val swBoostService = addToggle(cardTypes, "Boost Service (ON: 10-20ms Fast | OFF: 50-300ms Human)", prefs.allowPostServer()) {}
        val swUnlabeled = addToggle(cardTypes, "Unlabeled Booking (बिना अमाउंट वाली राइड)", prefs.allowUnlabeled()) {}
        val swExtraTrip = addToggle(cardTypes, "Multi-Stop Ride (1, 2, 3 स्टॉप वाली राइड)", prefs.allowExtraTrip()) {}
        val swExtraTip = addToggle(cardTypes, "Extra Tip / Surcharge Ride ON/OFF", prefs.allowExtraTip()) {}

        fun makeTipInputRow(parent: LinearLayout, title: String, initVal: Float): EditText {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding((4 * resources.displayMetrics.density).toInt(), (8 * resources.displayMetrics.density).toInt(), (4 * resources.displayMetrics.density).toInt(), (8 * resources.displayMetrics.density).toInt())
            }
            val lbl = TextView(ctx).apply {
                text = title
                setTextColor(Color.parseColor("#E6EDF3"))
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val et = EditText(ctx).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setText(if (initVal > 0f) String.format(Locale.US, "%.0f", initVal) else "")
                hint = "0"
                setHintTextColor(Color.parseColor("#6E7681"))
                setTextColor(Color.parseColor("#38BDF8"))
                gravity = android.view.Gravity.CENTER
                textSize = 15f
                setPadding((12 * resources.displayMetrics.density).toInt(), (8 * resources.displayMetrics.density).toInt(), (12 * resources.displayMetrics.density).toInt(), (8 * resources.displayMetrics.density).toInt())
                setBackgroundColor(Color.parseColor("#161B22"))
                layoutParams = LinearLayout.LayoutParams((96 * resources.displayMetrics.density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            row.addView(lbl)
            row.addView(et)
            parent.addView(row)
            return et
        }

        val tipBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (prefs.allowExtraTip()) View.VISIBLE else View.GONE
        }
        val etMinTip = makeTipInputRow(tipBox, "Minimum Extra Tip (₹)", prefs.minExtraTip())
        val etMaxTip = makeTipInputRow(tipBox, "Maximum Extra Tip (₹)", prefs.maxExtraTip())
        cardTypes.addView(tipBox)
        swExtraTip.setOnCheckedChangeListener { _, checked ->
            tipBox.visibility = if (checked) View.VISIBLE else View.GONE
        }

        // 2. Travel & Pickup Distance
        val cardDist = sectionCard("2. Travel & Pickup Distance", true)
        val slMinTrip = addSliderWithInput(cardDist, "Minimum Travel Distance", "km", 0f, 100f, 0.1f, prefs.minTripKm())
        val slMaxTrip = addSliderWithInput(cardDist, "Maximum Travel Distance", "km", 0f, 100f, 0.1f, prefs.maxTripKm())
        val swPickupActive = addToggle(cardDist, "Trip Pickup Distance Active", prefs.pickupActive()) {}
        val slMaxPickup = addSliderWithInput(cardDist, "Max Pickup Distance", "km", 0.1f, 20f, 0.1f, prefs.maxPickupKm())
        slMaxPickup.isEnabled = prefs.pickupActive()
        swPickupActive.setOnCheckedChangeListener { _, checked -> slMaxPickup.isEnabled = checked }

        // 3. Earning & Per-Km Rate (Fixed Minimum Km Match Base removed)
        val cardEarn = sectionCard("3. Earning & Per-Km Rate", prefs.earningFilterEnabled())
        val swEarning = addToggle(cardEarn, "Earning Filter ON/OFF", prefs.earningFilterEnabled()) {}
        val earningBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (prefs.earningFilterEnabled()) View.VISIBLE else View.GONE
        }
        val slMinFare = addSliderWithInput(earningBox, "Minimum Fare", "₹", 50f, 1000f, 1f, prefs.minFare().coerceIn(50f, 1000f))
        val slMaxFare = addSliderWithInput(earningBox, "Maximum Fare", "₹", 50f, 1000f, 1f, prefs.maxFare().coerceIn(50f, 1000f))
        cardEarn.addView(earningBox)
        swEarning.setOnCheckedChangeListener { _, checked ->
            earningBox.visibility = if (checked) View.VISIBLE else View.GONE
            styleCard(cardEarn, checked)
        }
        val slMinRate = addSliderWithInput(cardEarn, "Minimum Per Km Rate", "₹/km", 0f, 50f, 0.5f, prefs.minPerKmRate())

        // 4. Area & Go-To Control (Each has its own ON/OFF switch + View More/Hide arrow)
        val cardAreas = sectionCard("4. Area & Go-To Control", true)
        val (swGoTo, dropItems) = addCollapsibleAreaSection(
            cardAreas,
            "Go-To Mode — कहाँ जाना है (Allowed Drop)",
            "e.g. Sector 62, Noida",
            prefs.goToEnabled(),
            prefs.allowedDropAreas()
        )
        val (swBlockedDrop, blockedItems) = addCollapsibleAreaSection(
            cardAreas,
            "कहाँ नहीं जाना है (Blocked Drop Areas)",
            "e.g. Ghaziabad, Old Delhi",
            prefs.blockedAreasEnabled(),
            prefs.blockedAreas()
        )
        val (swBlockedPickup, blockedPickupItems) = addCollapsibleAreaSection(
            cardAreas,
            "कहाँ से पिकअप नहीं करना है (Blocked Pickup)",
            "e.g. Anand Vihar, Kaushambi",
            prefs.blockedPickupEnabled(),
            prefs.allowedPickupAreas()
        )

        // 5. Floating Bubble, Voice & Screen
        val cardControls = sectionCard("5. Floating Bubble, Voice & Screen", true)
        val swBubble = addToggle(cardControls, "Floating Button ON/OFF", prefs.floatingBubbleEnabled()) { enabled ->
            prefs.setFloatingBubbleEnabled(enabled)
            val intent = Intent(ctx, OverlayService::class.java)
            if (enabled) ctx.startForegroundService(intent) else ctx.stopService(intent)
        }
        val swSpeak = addToggle(cardControls, "Speak on Ride Accept (बोल के बताओ)", prefs.speakOnAccept()) {}
        val swScreenOff = addToggle(cardControls, "Accept Ride While Screen Off/On", prefs.acceptWhileScreenOff()) {}

        // 6. Bottom Action Buttons
        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 8 }
        }

        val btnReset = Button(ctx).apply {
            text = "Restore Default"
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#334155"))
                cornerRadius = 22f
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 14 }
            setOnClickListener {
                prefs.resetDefaults()
                Toast.makeText(ctx, "Default rules restored!", Toast.LENGTH_SHORT).show()
                parentFragmentManager.beginTransaction().detach(this@RulesFragment).attach(this@RulesFragment).commit()
            }
        }

        val btnSave = Button(ctx).apply {
            text = "Save Rules"
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00C853"))
                cornerRadius = 22f
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 14 }
            setOnClickListener {
                prefs.setAllowPostServer(swBoostService.isChecked)
                prefs.setAllowUnlabeled(swUnlabeled.isChecked)
                prefs.setAllowExtraTrip(swExtraTrip.isChecked)
                prefs.setAllowExtraTip(swExtraTip.isChecked)
                val minT = etMinTip.text.toString().trim().toFloatOrNull() ?: 0f
                val maxT = etMaxTip.text.toString().trim().toFloatOrNull() ?: 500f
                prefs.setMinExtraTip(minT)
                prefs.setMaxExtraTip(if (maxT >= minT) maxT else minT)

                prefs.setMinTripKm(slMinTrip.value)
                prefs.setMaxTripKm(slMaxTrip.value)
                prefs.setPickupActive(swPickupActive.isChecked)
                prefs.setMaxPickupKm(slMaxPickup.value)

                prefs.setEarningFilterEnabled(swEarning.isChecked)
                prefs.setMinFare(slMinFare.value)
                prefs.setMaxFare(slMaxFare.value)
                prefs.setMinPerKmRate(slMinRate.value)

                prefs.setGoToEnabled(swGoTo.isChecked)
                prefs.setAllowedDropAreas(serializeAreaItems(dropItems))
                prefs.setBlockedAreasEnabled(swBlockedDrop.isChecked)
                prefs.setBlockedAreas(serializeAreaItems(blockedItems))
                prefs.setBlockedPickupEnabled(swBlockedPickup.isChecked)
                prefs.setAllowedPickupAreas(serializeAreaItems(blockedPickupItems))

                prefs.setFloatingBubbleEnabled(swBubble.isChecked)
                prefs.setSpeakOnAccept(swSpeak.isChecked)
                prefs.setAcceptWhileScreenOff(swScreenOff.isChecked)

                Toast.makeText(ctx, "✅ Rules Saved Successfully!", Toast.LENGTH_SHORT).show()
            }
        }

        btnRow.addView(btnReset)
        btnRow.addView(btnSave)
        root.addView(btnRow)

        return scroll
    }
}
