package com.example.app404

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.slider.Slider
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class RulesFragment : Fragment() {
    private lateinit var prefs: RulesPrefs
    private lateinit var btnSaveApply: Button
    private var isBinding = false

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun markDirty() {
        if (!isBinding && ::btnSaveApply.isInitialized) {
            btnSaveApply.visibility = View.VISIBLE
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        prefs = RulesPrefs(ctx)
        isBinding = true

        val topMarginPx = (resources.displayMetrics.heightPixels * 0.10f).toInt()

        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(Color.parseColor("#0B0F17"))
            isFillViewport = true
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), topMarginPx, dp(14), dp(36))
        }
        scroll.addView(root)

        fun makeCard(title: String): LinearLayout {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#131A26"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.parseColor("#233044"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14) }
            }
            val tv = TextView(ctx).apply {
                text = title
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 0, 0, dp(10))
            }
            card.addView(tv)
            root.addView(card)
            return card
        }

        fun addSwitchRow(parent: LinearLayout, label: String, checked: Boolean, onToggle: ((Boolean) -> Unit)? = null): Switch {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
            }
            val tv = TextView(ctx).apply {
                text = label
                setTextColor(Color.parseColor("#E6EDF3"))
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val sw = Switch(ctx).apply {
                isChecked = checked
                setOnCheckedChangeListener { _, isChecked ->
                    markDirty()
                    onToggle?.invoke(isChecked)
                }
            }
            row.addView(tv)
            row.addView(sw)
            parent.addView(row)
            return sw
        }

        fun addSliderRow(parent: LinearLayout, title: String, unit: String, minV: Float, maxV: Float, step: Float, initV: Float): Slider {
            fun fmtVal(v: Float): String = if (step >= 1f) String.format(Locale.US, "%.0f", v) else String.format(Locale.US, "%.1f", v)
            val safeInit = initV.coerceIn(minV, maxV)

            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(8), dp(4), dp(2))
            }
            val lbl = TextView(ctx).apply {
                text = title
                setTextColor(Color.parseColor("#E6EDF3"))
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val pill = TextView(ctx).apply {
                text = "${fmtVal(safeInit)} $unit"
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0D2238"))
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), Color.parseColor("#38BDF8"))
                }
            }
            header.addView(lbl)
            header.addView(pill)
            parent.addView(header)

            val slider = Slider(ctx).apply {
                valueFrom = minV
                valueTo = maxV
                stepSize = step
                value = (Math.round((safeInit - minV) / step) * step + minV).coerceIn(minV, maxV)
                addOnChangeListener { _, v, fromUser ->
                    pill.text = "${fmtVal(v)} $unit"
                    if (fromUser) markDirty()
                }
            }
            parent.addView(slider)

            pill.setOnClickListener {
                val input = EditText(ctx).apply {
                    inputType = if (step >= 1f) InputType.TYPE_CLASS_NUMBER else (InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
                    setText(fmtVal(slider.value))
                    setSelection(text.length)
                }
                AlertDialog.Builder(ctx)
                    .setTitle("$title (${fmtVal(minV)} - ${fmtVal(maxV)} $unit)")
                    .setView(input)
                    .setPositiveButton("OK") { _, _ ->
                        val raw = input.text.toString().trim().toFloatOrNull() ?: return@setPositiveButton
                        val clamped = raw.coerceIn(minV, maxV)
                        val snapped = (Math.round((clamped - minV) / step) * step + minV).coerceIn(minV, maxV)
                        slider.value = snapped
                        pill.text = "${fmtVal(snapped)} $unit"
                        markDirty()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            return slider
        }

        // =========================================================
        // 1. Booking Type Filter
        // =========================================================
        val card1 = makeCard("1. Booking Type Filter")
        val swBoost = addSwitchRow(card1, "Boost Service (ON: 10-20ms | OFF: 50-300ms Human)", prefs.allowPostServer())
        val swUnlabeled = addSwitchRow(card1, "Unlabeled Booking (बिना अमाउंट वाली राइड)", prefs.allowUnlabeled())
        val swMultiStop = addSwitchRow(card1, "Multi-Stop Ride (1, 2, 3 स्टॉप वाली राइड)", prefs.allowExtraTrip())

        val tipBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (prefs.allowExtraTip()) View.VISIBLE else View.GONE
        }
        val swExtraTip = addSwitchRow(card1, "Extra Tip / Surcharge Ride ON/OFF", prefs.allowExtraTip()) { on ->
            tipBox.visibility = if (on) View.VISIBLE else View.GONE
        }

        val tipRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        val tipLbl = TextView(ctx).apply {
            text = "Minimum Extra Tip (₹ 0 - 500)"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val etMinTip = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(if (prefs.minExtraTip() > 0f) String.format(Locale.US, "%.0f", prefs.minExtraTip()) else "0")
            setTextColor(Color.parseColor("#38BDF8"))
            gravity = Gravity.CENTER
            textSize = 15f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0D2238"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.parseColor("#38BDF8"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(92), LinearLayout.LayoutParams.WRAP_CONTENT)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { markDirty() }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        tipRow.addView(tipLbl)
        tipRow.addView(etMinTip)
        tipBox.addView(tipRow)
        card1.addView(tipBox)

        // =========================================================
        // 2. Travel & Pickup Distance
        // =========================================================
        val card2 = makeCard("2. Travel & Pickup Distance")
        val slMinTrip = addSliderRow(card2, "Minimum Travel Distance (0 - 10 km)", "km", 0.0f, 10.0f, 0.1f, prefs.minTripKm())
        val slMaxTrip = addSliderRow(card2, "Maximum Travel Distance (0 - 200 km)", "km", 0.0f, 200.0f, 0.1f, prefs.maxTripKm())

        val pickupBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (prefs.pickupActive()) View.VISIBLE else View.GONE
        }
        val swPickupActive = addSwitchRow(card2, "Trip Pickup Distance Active", prefs.pickupActive()) { on ->
            pickupBox.visibility = if (on) View.VISIBLE else View.GONE
        }
        val basePickupNote = TextView(ctx).apply {
            text = "Base Pickup Distance: 0.0 km (Fixed)"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setPadding(dp(4), dp(4), dp(4), dp(2))
        }
        pickupBox.addView(basePickupNote)
        val slMaxPickup = addSliderRow(pickupBox, "Maximum Pickup Distance (0.1 - 10 km)", "km", 0.1f, 10.0f, 0.1f, prefs.maxPickupKm())
        card2.addView(pickupBox)

        // =========================================================
        // 3. Earning & Per-Km Rate
        // =========================================================
        val card3 = makeCard("3. Earning & Per-Km Rate")
        val earningBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (prefs.earningFilterEnabled()) View.VISIBLE else View.GONE
        }
        val swEarning = addSwitchRow(card3, "Earning Filter ON/OFF", prefs.earningFilterEnabled()) { on ->
            earningBox.visibility = if (on) View.VISIBLE else View.GONE
        }
        val slMinFare = addSliderRow(earningBox, "Minimum Fare (₹50 - ₹500)", "₹", 50f, 500f, 1f, prefs.minFare())
        val slMaxFare = addSliderRow(earningBox, "Maximum Fare (₹50 - ₹2000)", "₹", 50f, 2000f, 1f, prefs.maxFare())

        val perKmBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (prefs.perKmEnabled()) View.VISIBLE else View.GONE
        }
        val swPerKm = addSwitchRow(earningBox, "Per-Km Rate Check ON/OFF", prefs.perKmEnabled()) { on ->
            perKmBox.visibility = if (on) View.VISIBLE else View.GONE
        }
        val slPerKm = addSliderRow(perKmBox, "Minimum Per Km Rate (₹8 - ₹50/km)", "₹/km", 8f, 50f, 0.5f, prefs.minPerKmRate())
        earningBox.addView(perKmBox)
        card3.addView(earningBox)

        // =========================================================
        // 4. Area & Go-To Control (with View More / Hide)
        // =========================================================
        val card4 = makeCard("4. Area & Go-To Control")

        fun buildAreaSection(
            parent: LinearLayout,
            switchTitle: String,
            hintText: String,
            initEnabled: Boolean,
            initJson: String
        ): Pair<Switch, () -> String> {
            val items = mutableListOf<Pair<String, Boolean>>()
            val trimmed = initJson.trim()
            if (trimmed.startsWith("[")) {
                try {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val n = o.optString("name", "").trim()
                        if (n.isNotEmpty()) items.add(Pair(n, o.optBoolean("enabled", true)))
                    }
                } catch (_: Throwable) {}
            } else if (trimmed.isNotEmpty()) {
                trimmed.split(",", "\n", ";").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                    items.add(Pair(it, true))
                }
            }

            var expanded = false
            val sectionBox = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                visibility = if (initEnabled) View.VISIBLE else View.GONE
                setPadding(dp(4), dp(4), dp(4), dp(8))
            }
            val sw = addSwitchRow(parent, switchTitle, initEnabled) { on ->
                sectionBox.visibility = if (on) View.VISIBLE else View.GONE
            }

            val inputRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val etArea = EditText(ctx).apply {
                hint = hintText
                setHintTextColor(Color.parseColor("#64748B"))
                setTextColor(Color.WHITE)
                textSize = 13f
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0F172A"))
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), Color.parseColor("#334155"))
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) }
            }
            val btnAdd = Button(ctx).apply {
                text = "+ Add"
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#0284C7"))
            }
            inputRow.addView(etArea)
            inputRow.addView(btnAdd)
            sectionBox.addView(inputRow)

            val listContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val btnToggleMore = TextView(ctx).apply {
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(4), dp(6), dp(4), dp(4))
            }

            fun renderList() {
                listContainer.removeAllViews()
                val showCount = if (expanded) items.size else minOf(2, items.size)
                for (idx in 0 until showCount) {
                    val (name, active) = items[idx]
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(8), dp(6), dp(8), dp(6))
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#1E293B"))
                            cornerRadius = dp(8).toFloat()
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(6) }
                    }
                    val tvName = TextView(ctx).apply {
                        text = name
                        setTextColor(if (active) Color.parseColor("#E2E8F0") else Color.parseColor("#64748B"))
                        textSize = 13f
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val itemSw = Switch(ctx).apply {
                        isChecked = active
                        setOnCheckedChangeListener { _, isChecked ->
                            items[idx] = Pair(name, isChecked)
                            markDirty()
                        }
                    }
                    val btnDel = TextView(ctx).apply {
                        text = " ✕ "
                        setTextColor(Color.parseColor("#F87171"))
                        textSize = 15f
                        setPadding(dp(8), 0, dp(4), 0)
                        setOnClickListener {
                            items.removeAt(idx)
                            markDirty()
                            renderList()
                        }
                    }
                    row.addView(tvName)
                    row.addView(itemSw)
                    row.addView(btnDel)
                    listContainer.addView(row)
                }

                if (items.size > 2) {
                    btnToggleMore.visibility = View.VISIBLE
                    btnToggleMore.text = if (expanded) "▲ Hide (${items.size - 2} hidden)" else "▼ View More (${items.size - 2} more)"
                } else {
                    btnToggleMore.visibility = View.GONE
                }
            }

            btnToggleMore.setOnClickListener {
                expanded = !expanded
                renderList()
            }

            btnAdd.setOnClickListener {
                val txt = etArea.text.toString().trim()
                if (txt.isNotEmpty()) {
                    items.add(0, Pair(txt, true))
                    etArea.setText("")
                    markDirty()
                    renderList()
                }
            }

            sectionBox.addView(listContainer)
            sectionBox.addView(btnToggleMore)
            parent.addView(sectionBox)
            renderList()

            val serializer: () -> String = {
                val arr = JSONArray()
                for ((n, act) in items) {
                    arr.put(JSONObject().apply { put("name", n); put("enabled", act) })
                }
                arr.toString()
            }
            return Pair(sw, serializer)
        }

        val (swGoTo, getGoToJson) = buildAreaSection(
            card4,
            "Go-To Mode (कहाँ जाना है - Strictly Only Here)",
            "Enter Go-To Drop Area (e.g. Sector 18)",
            prefs.goToEnabled(),
            prefs.allowedDropAreas()
        )
        val (swBlockedDrop, getBlockedDropJson) = buildAreaSection(
            card4,
            "Blocked Drop Areas (कहाँ नहीं जाना है)",
            "Enter Blocked Drop / Short Label",
            prefs.blockedAreasEnabled(),
            prefs.blockedAreas()
        )
        val (swBlockedPickup, getBlockedPickupJson) = buildAreaSection(
            card4,
            "Blocked Pickup Areas (जहाँ से पिकअप नहीं करना है)",
            "Enter Blocked Pickup Location",
            prefs.blockedPickupEnabled(),
            prefs.allowedPickupAreas()
        )

        // =========================================================
        // 5. Floating, Voice & Screen Controls
        // =========================================================
        val card5 = makeCard("5. Floating, Voice & Screen Controls")
        val swFloating = addSwitchRow(card5, "Floating Button ON/OFF", prefs.floatingEnabled())
        val swSpeak = addSwitchRow(card5, "Speak on Ride Accept (राइड एक्सेप्ट होने पर बोलें)", prefs.speakOnAccept())
        val swScreenOff = addSwitchRow(card5, "Accept When Screen OFF (स्क्रीन ऑफ होने पर भी उठाएं)", prefs.acceptScreenOff())
        val swActivate18 = addSwitchRow(card5, "₹18/km", prefs.activateBeforeAccept())
        val swOnTripLock = addSwitchRow(card5, "On-Trip Lock (राइड एक्सेप्ट पर लॉक)", prefs.onTripLockEnabled())

        // =========================================================
        // Bottom Buttons: Restore Default + Conditional Save & Apply
        // =========================================================
        val btnRestore = Button(ctx).apply {
            text = "Restore Default"
            setTextColor(Color.parseColor("#E2E8F0"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(10) }
        }

        btnSaveApply = Button(ctx).apply {
            text = "Save & Apply Rules"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#16A34A"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        btnRestore.setOnClickListener {
            prefs.restoreDefaults()
            Toast.makeText(ctx, "Default rules restored", Toast.LENGTH_SHORT).show()
            parentFragmentManager.beginTransaction().detach(this).attach(this).commitAllowingStateLoss()
        }

        btnSaveApply.setOnClickListener {
            val minT = (etMinTip.text.toString().trim().toFloatOrNull() ?: 0f).coerceIn(0f, 500f)
            val minTrip = slMinTrip.value
            val maxTrip = if (slMaxTrip.value >= minTrip) slMaxTrip.value else minTrip
            val minF = slMinFare.value
            val maxF = if (slMaxFare.value >= minF) slMaxFare.value else minF

            prefs.setAllowPostServer(swBoost.isChecked)
            prefs.setAllowUnlabeled(swUnlabeled.isChecked)
            prefs.setAllowExtraTrip(swMultiStop.isChecked)
            prefs.setAllowExtraTip(swExtraTip.isChecked)
            prefs.setMinExtraTip(minT)

            prefs.setMinTripKm(minTrip)
            prefs.setMaxTripKm(maxTrip)
            prefs.setPickupActive(swPickupActive.isChecked)
            prefs.setMaxPickupKm(slMaxPickup.value)

            prefs.setEarningFilterEnabled(swEarning.isChecked)
            prefs.setMinFare(minF)
            prefs.setMaxFare(maxF)
            prefs.setPerKmEnabled(swPerKm.isChecked)
            prefs.setMinPerKmRate(slPerKm.value)

            prefs.setGoToEnabled(swGoTo.isChecked)
            prefs.setAllowedDropAreas(getGoToJson())
            prefs.setBlockedAreasEnabled(swBlockedDrop.isChecked)
            prefs.setBlockedAreas(getBlockedDropJson())
            prefs.setBlockedPickupEnabled(swBlockedPickup.isChecked)
            prefs.setAllowedPickupAreas(getBlockedPickupJson())

            prefs.setFloatingEnabled(swFloating.isChecked)
            prefs.setSpeakOnAccept(swSpeak.isChecked)
            prefs.setAcceptScreenOff(swScreenOff.isChecked)
            prefs.setActivateBeforeAccept(swActivate18.isChecked)
            prefs.setOnTripLockEnabled(swOnTripLock.isChecked)

            val ovIntent = Intent(ctx, OverlayService::class.java)
            if (swFloating.isChecked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(ovIntent)
                else ctx.startService(ovIntent)
            } else {
                ctx.stopService(ovIntent)
            }

            btnSaveApply.visibility = View.GONE
            Toast.makeText(ctx, "✅ Rules Saved & Applied!", Toast.LENGTH_SHORT).show()
        }

        root.addView(btnRestore)
        root.addView(btnSaveApply)

        isBinding = false
        return scroll
    }
}
