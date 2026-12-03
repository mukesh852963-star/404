package com.example.app404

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

class RulesFragment : Fragment() {

    private val prefs by lazy { RulesPrefs.create(requireContext()) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(Color.parseColor("#0F172A"))
            isFillViewport = true
        }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 36, 36, 64)
        }
        scroll.addView(root)

        fun sectionCard(title: String): LinearLayout {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(32, 28, 32, 28)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1E293B"))
                    cornerRadius = 28f
                    setStroke(2, Color.parseColor("#334155"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 28 }
            }
            val header = TextView(ctx).apply {
                text = title
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 0, 0, 18)
            }
            card.addView(header)
            root.addView(card)
            return card
        }

        fun addToggle(parent: LinearLayout, label: String, initial: Boolean, onChange: (Boolean) -> Unit): SwitchMaterial {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 10, 0, 10)
            }
            val tv = TextView(ctx).apply {
                text = label
                setTextColor(Color.parseColor("#F1F5F9"))
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val sw = SwitchMaterial(ctx).apply {
                isChecked = initial
                setOnCheckedChangeListener { _, checked -> onChange(checked) }
            }
            row.addView(tv)
            row.addView(sw)
            parent.addView(row)
            return sw
        }

        fun addSlider(parent: LinearLayout, title: String, unit: String, minVal: Float, maxVal: Float, step: Float, initial: Float): Slider {
            val tv = TextView(ctx).apply {
                text = "$title: ${String.format("%.1f", initial)} $unit"
                setTextColor(Color.parseColor("#E2E8F0"))
                textSize = 13.5f
                setPadding(0, 12, 0, 2)
            }
            val slider = Slider(ctx).apply {
                valueFrom = minVal
                valueTo = maxVal
                stepSize = step
                value = initial.coerceIn(minVal, maxVal)
                addOnChangeListener { _, value, _ ->
                    tv.text = "$title: ${String.format("%.1f", value)} $unit"
                }
            }
            parent.addView(tv)
            parent.addView(slider)
            return slider
        }

        fun addInput(parent: LinearLayout, hintText: String, initial: String): EditText {
            val et = EditText(ctx).apply {
                hint = hintText
                setText(initial)
                setTextColor(Color.WHITE)
                setHintTextColor(Color.parseColor("#94A3B8"))
                textSize = 13.5f
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                setPadding(24, 20, 24, 20)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0F172A"))
                    cornerRadius = 18f
                    setStroke(2, Color.parseColor("#475569"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 10; bottomMargin = 14 }
            }
            parent.addView(et)
            return et
        }

        // 1. Booking Type Filter (Rapido & Porter removed)
        val cardTypes = sectionCard("1. Booking Type Filter")
        val swPostServer = addToggle(cardTypes, "Post Server / Postpaid Booking", prefs.allowPostServer()) {}
        val swUnlabeled = addToggle(cardTypes, "Unlabeled Booking (बिना लेबल वाली बुकिंग)", prefs.allowUnlabeled()) {}
        val swExtraTrip = addToggle(cardTypes, "Extra Trip / Multi-Stop Ride", prefs.allowExtraTrip()) {}

        // 2. Travel & Pickup Distance
        val cardDist = sectionCard("2. Travel & Pickup Distance")
        val slMinTrip = addSlider(cardDist, "Minimum Travel Distance", "km", 0f, 30f, 0.5f, prefs.minTripKm())
        val slMaxTrip = addSlider(cardDist, "Maximum Travel Distance", "km", 1f, 80f, 1f, prefs.maxTripKm())
        val swPickupActive = addToggle(cardDist, "Trip Pickup Distance Active", prefs.pickupActive()) {}
        val slMaxPickup = addSlider(cardDist, "Max Pickup Distance", "km", 0.5f, 15f, 0.5f, prefs.maxPickupKm())
        slMaxPickup.isEnabled = prefs.pickupActive()
        swPickupActive.setOnCheckedChangeListener { _, checked -> slMaxPickup.isEnabled = checked }

        // 3. Earning & Per-Km Rate (Per-Hour removed, Min/Max Fare inside Earning Filter)
        val cardEarn = sectionCard("3. Earning & Per-Km Rate")
        val swEarning = addToggle(cardEarn, "Earning Filter ON/OFF", prefs.earningFilterEnabled()) {}
        val earningBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (prefs.earningFilterEnabled()) View.VISIBLE else View.GONE
        }
        val slMinFare = addSlider(earningBox, "Minimum Fare", "₹", 10f, 500f, 5f, prefs.minFare())
        val slMaxFare = addSlider(earningBox, "Maximum Fare", "₹", 50f, 5000f, 25f, prefs.maxFare())
        cardEarn.addView(earningBox)
        swEarning.setOnCheckedChangeListener { _, checked ->
            earningBox.visibility = if (checked) View.VISIBLE else View.GONE
        }

        val slMinRate = addSlider(cardEarn, "Minimum Per Km Rate", "₹/km", 0f, 50f, 0.5f, prefs.minPerKmRate())
        val slFixedMinKm = addSlider(cardEarn, "Fixed Minimum Km Match Base", "km", 0f, 25f, 0.5f, prefs.fixedMinKm())

        // 4. Go-To & Multiple Route Control
        val cardGoTo = sectionCard("4. Go-To & Route Control")
        val swGoTo = addToggle(cardGoTo, "Go-To Mode (Slide ON/OFF)", prefs.goToEnabled()) {}
        val etDrop = addInput(cardGoTo, "कहाँ जाना है (Allowed Drop Areas: e.g. Sector 62, Noida)", prefs.allowedDropAreas())
        val etBlocked = addInput(cardGoTo, "कहाँ नहीं जाना है (Blocked Areas: e.g. Ghaziabad, Old Delhi)", prefs.blockedAreas())
        val etPickup = addInput(cardGoTo, "कहाँ से पिकअप करना है (Allowed Pickup Areas)", prefs.allowedPickupAreas())
        val etMultiRoute = addInput(cardGoTo, "Multiple Routes (कॉमा से कई रूट लिखें)", prefs.multipleRoutes())

        // 5. Floating Button, Voice & Screen-Off Accept
        val cardControls = sectionCard("5. Floating Bubble, Voice & Screen")
        val swBubble = addToggle(cardControls, "Floating Button ON/OFF", prefs.floatingBubbleEnabled()) { enabled ->
            prefs.setFloatingBubbleEnabled(enabled)
            val intent = Intent(ctx, OverlayService::class.java)
            if (enabled) ctx.startForegroundService(intent) else ctx.stopService(intent)
        }
        val swSpeak = addToggle(cardControls, "Speak on Ride Accept (बोल के बताओ)", prefs.speakOnAccept()) {}
        val swScreenOff = addToggle(cardControls, "Accept Ride While Screen Off/On", prefs.acceptWhileScreenOff()) {}

        // 6. Bottom Action Buttons: Restore Default & Save Rules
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
                setColor(Color.parseColor("#475569"))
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
                prefs.setAllowedDropAreas(etDrop.text.toString())
                prefs.setBlockedAreas(etBlocked.text.toString())
                prefs.setAllowedPickupAreas(etPickup.text.toString())
                prefs.setMultipleRoutes(etMultiRoute.text.toString())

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
