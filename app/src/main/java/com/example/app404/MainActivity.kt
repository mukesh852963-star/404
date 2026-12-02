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
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, statusFragment)
                        .commit()
                    true
                }
                R.id.nav_rules -> {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, rulesFragment)
                        .commit()
                    true
                }
                R.id.nav_activity -> {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, activityFragment)
                        .commit()
                    true
                }
                R.id.nav_checks -> {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, checksFragment)
                        .commit()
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