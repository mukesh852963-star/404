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
                    valuePill.text = "${String.format(Locale.US, "%.1f", value)} $unit"
                }
            }

            valuePill.setOnClickListener {
                val input = EditText(ctx).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    setText(String.format(Locale.US, "%.1f", slider.value))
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
                            valuePill.text = "${String.format(Locale.US, "%.1f", snapped)} $unit"
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }

            parent.addView(headerRow)
            parent.addView(slider)
            return slider
        }

        fun addAreaManager(parent: LinearLayout, title: String, hintText: String, initialRaw: String): MutableList<AreaRuleItem> {
            val items = loadAreaItems(initialRaw)
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(20, 16, 20, 16)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0B1220"))
                    cornerRadius = 20f
                    setStroke(2, Color.parseColor("#334155"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 10; bottomMargin = 12 }
            }
            val lbl = TextView(ctx).apply {
                text = title
                setTextColor(Color.parseColor("#93C5FD"))
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 0, 0, 10)
            }
            box.addView(lbl)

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
                    setColor(Color.parseColor("#111C30"))
                    cornerRadius = 14f
                    setStroke(2, Color.parseColor("#475569"))
                }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 }
            }
            val btnAdd = Button(ctx).apply {
                text = "+ Add"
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

            val listContainer = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 10, 0, 0)
            }
            box.addView(listContainer)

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
                    val sw = SwitchMaterial(ctx).apply {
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
                    itemRow.addView(sw)
                    itemRow.addView(delBtn)
                    listContainer.addView(itemRow)
                }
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
                    renderList()
                }
            }

            renderList()
            parent.addView(box)
            return items
        }

        // 1. Booking Type Filter
        val cardTypes = sectionCard("1. Booking Type Filter", true)
        val swPostServer = addToggle(cardTypes, "Post Server / Postpaid Booking", prefs.allowPostServer()) {}
        val swUnlabeled = addToggle(cardTypes, "Unlabeled Booking (बिना लेबल वाली बुकिंग)", prefs.allowUnlabeled()) {}
        val swExtraTrip = addToggle(cardTypes, "Extra Trip / Multi-Stop Ride", prefs.allowExtraTrip()) {}

        // 2. Travel & Pickup Distance
        val cardDist = sectionCard("2. Travel & Pickup Distance", true)
        val slMinTrip = addSliderWithInput(cardDist, "Minimum Travel Distance", "km", 0f, 30f, 0.5f, prefs.minTripKm())
        val slMaxTrip = addSliderWithInput(cardDist, "Maximum Travel Distance", "km", 1f, 80f, 0.5f, prefs.maxTripKm())
        val swPickupActive = addToggle(cardDist, "Trip Pickup Distance Active", prefs.pickupActive()) {}
        val slMaxPickup = addSliderWithInput(cardDist, "Max Pickup Distance", "km", 0.5f, 15f, 0.5f, prefs.maxPickupKm())
        slMaxPickup.isEnabled = prefs.pickupActive()
        swPickupActive.setOnCheckedChangeListener { _, checked -> slMaxPickup.isEnabled = checked }

        // 3. Earning & Per-Km Rate
        val cardEarn = sectionCard("3. Earning & Per-Km Rate", prefs.earningFilterEnabled())
        val swEarning = addToggle(cardEarn, "Earning Filter ON/OFF", prefs.earningFilterEnabled()) {}
        val earningBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (prefs.earningFilterEnabled()) View.VISIBLE else View.GONE
        }
        val slMinFare = addSliderWithInput(earningBox, "Minimum Fare", "₹", 10f, 500f, 5f, prefs.minFare())
        val slMaxFare = addSliderWithInput(earningBox, "Maximum Fare", "₹", 50f, 5000f, 25f, prefs.maxFare())
        cardEarn.addView(earningBox)
        swEarning.setOnCheckedChangeListener { _, checked ->
            earningBox.visibility = if (checked) View.VISIBLE else View.GONE
            styleCard(cardEarn, checked)
        }
        val slMinRate = addSliderWithInput(cardEarn, "Minimum Per Km Rate", "₹/km", 0f, 50f, 0.5f, prefs.minPerKmRate())
        val slFixedMinKm = addSliderWithInput(cardEarn, "Fixed Minimum Km Match Base", "km", 0f, 25f, 0.5f, prefs.fixedMinKm())

        // 4. Go-To & Route Control with per-area ON/OFF switches
        val cardGoTo = sectionCard("4. Go-To & Route Control", prefs.goToEnabled())
        val swGoTo = addToggle(cardGoTo, "Go-To Mode (Slide ON/OFF)", prefs.goToEnabled()) {}
        swGoTo.setOnCheckedChangeListener { _, checked -> styleCard(cardGoTo, checked) }
        val dropItems = addAreaManager(cardGoTo, "कहाँ जाना है (Allowed Drop Areas)", "e.g. Sector 62, Noida", prefs.allowedDropAreas())
        val blockedItems = addAreaManager(cardGoTo, "कहाँ नहीं जाना है (Blocked Areas)", "e.g. Ghaziabad, Old Delhi", prefs.blockedAreas())
        val pickupItems = addAreaManager(cardGoTo, "कहाँ से पिकअप करना है (Allowed Pickup Areas)", "e.g. Sector 18, Botanical", prefs.allowedPickupAreas())
        val multiRouteItems = addAreaManager(cardGoTo, "Multiple Routes (कई रूट)", "e.g. Pari Chowk, Expressway", prefs.multipleRoutes())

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
                prefs.setAllowPostServer(swPostServer.isChecked)
                prefs.setAllowUnlabeled(swUnlabeled.isChecked)
                prefs.setAllowExtraTrip(swExtraTrip.isChecked)

                prefs.setMinTripKm(slMinTrip.value)
                prefs.setMaxTripKm(slMaxTrip.value)
                prefs.setPickupActive(swPickupActive.isChecked)
                prefs.setMaxPickupKm(slMaxPickup.value)

                prefs.setEarningFilterEnabled(swEarning.isChecked)
                prefs.setMinFare(slMinFare.value)
                prefs.setMaxFare(slMaxFare.value)
                prefs.setMinPerKmRate(slMinRate.value)
                prefs.setFixedMinKm(slFixedMinKm.value)

                prefs.setGoToEnabled(swGoTo.isChecked)
                prefs.setAllowedDropAreas(serializeAreaItems(dropItems))
                prefs.setBlockedAreas(serializeAreaItems(blockedItems))
                prefs.setAllowedPickupAreas(serializeAreaItems(pickupItems))
                prefs.setMultipleRoutes(serializeAreaItems(multiRouteItems))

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
