package com.example.app404

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.app404.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var statusFragment: StatusFragment
    private lateinit var rulesFragment: RulesFragment
    private lateinit var activityFragment: ActivityFragment
    private lateinit var checksFragment: ChecksFragment

    private val prefs by lazy { getSharedPreferences("gate_404_prefs", Context.MODE_PRIVATE) }
    private val defaultMobile = "8899574433"
    private val defaultAccessCode = "1075"

    override fun onResume() {
        super.onResume()
        UpdateManager.checkAndEnforceOnActivity(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (!prefs.getBoolean("is_logged_in", false)) {
            binding.root.visibility = View.INVISIBLE
            showLoginPopup()
        } else {
            initMainUi()
        }
    }

    private fun showLoginPopup() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }

        val mobileInput = EditText(this).apply {
            hint = "Mobile Number"
            inputType = InputType.TYPE_CLASS_PHONE
            setText(defaultMobile)
        }

        val codeInput = EditText(this).apply {
            hint = "Access Code"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setText(defaultAccessCode)
        }

        val loginBtn = Button(this).apply {
            text = "Login"
        }

        box.addView(mobileInput)
        box.addView(codeInput)
        box.addView(loginBtn)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Login")
            .setView(box)
            .setCancelable(false)
            .create()

        loginBtn.setOnClickListener {
            val mobile = mobileInput.text.toString().trim()
            val code = codeInput.text.toString().trim()

            if (mobile == defaultMobile && code == defaultAccessCode) {
                prefs.edit().putBoolean("is_logged_in", true).apply()
                dialog.dismiss()
                initMainUi()
            } else {
                Toast.makeText(this, "Invalid", Toast.LENGTH_SHORT).show()
            }
        }

        dialog.show()
    }

    private fun initMainUi() {
        binding.root.visibility = View.VISIBLE

        statusFragment = StatusFragment()
        rulesFragment = RulesFragment()
        activityFragment = ActivityFragment()
        checksFragment = ChecksFragment()

        val bottomNav = binding.bottomNavigation
        bottomNav.labelVisibilityMode = com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_LABELED

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_status -> {
                    try {
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, statusFragment)
                            .commit()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    true
                }
                R.id.nav_rules -> {
                    try {
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, rulesFragment)
                            .commit()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    true
                }
                R.id.nav_activity -> {
                    try {
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, activityFragment)
                            .commit()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    true
                }
                R.id.nav_checks -> {
                    try {
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, checksFragment)
                            .commit()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    true
                }
                else -> false
            }
        }

        bottomNav.selectedItemId = R.id.nav_status
    }

    companion object {
        fun newIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
    }
}
