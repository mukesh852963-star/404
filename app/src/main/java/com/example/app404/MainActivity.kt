package com.example.app404

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.app404.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var statusFragment: StatusFragment
    private lateinit var rulesFragment: RulesFragment
    private lateinit var activityFragment: ActivityFragment
    private lateinit var checksFragment: ChecksFragment

    
    override fun onResume() {
        super.onResume()
        UpdateManager.checkAndEnforceOnActivity(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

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
                android.widget.Toast.makeText(this, "Error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            }
                    true
                }
                R.id.nav_rules -> {
                    try {
                supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, rulesFragment)
                        .commit()
            } catch (e: Exception) {
                android.widget.Toast.makeText(this, "Error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            }
                    true
                }
                R.id.nav_activity -> {
                    try {
                supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, activityFragment)
                        .commit()
            } catch (e: Exception) {
                android.widget.Toast.makeText(this, "Error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            }
                    true
                }
                R.id.nav_checks -> {
                    try {
                supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, checksFragment)
                        .commit()
            } catch (e: Exception) {
                android.widget.Toast.makeText(this, "Error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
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