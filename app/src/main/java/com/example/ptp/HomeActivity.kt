package com.example.ptp

import android.annotation.SuppressLint
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.composition.PeerAdapter
import com.example.ptp.helper.P2pHelper
import com.example.ptp.helper.PermissionHelper
import com.example.ptp.`object`.P2pReceiver
import kotlinx.coroutines.launch

class HomeActivity : AppCompatActivity(R.layout.activity_home) {
    private val permissionHelper: PermissionHelper = PermissionHelper(this)
    private val p2pHelper: P2pHelper = P2pHelper(this)
    private lateinit var p2pReceiver: P2pReceiver
    private val peerAdapter = PeerAdapter()

    @SuppressLint("MissingPermission", "UseCompatLoadingForDrawables")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p2pHelper.init()
        p2pReceiver = P2pReceiver(p2pHelper.manager!!, p2pHelper.channel!!, this)

        val btnSearch = findViewById<Button>(R.id.search)
        btnSearch.setOnClickListener {
            permissionHelper.ensureP2pPermission(onGranted = {
                p2pHelper.discoverPeers()
            })
        }

        val recyclerView = findViewById<RecyclerView>(R.id.PeerView)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = peerAdapter
        recyclerView.addItemDecoration(
            DividerItemDecoration(this, DividerItemDecoration.VERTICAL).apply {
                setDrawable(ContextCompat.getDrawable(this@HomeActivity, R.drawable.divider_2dp)!!)
            }
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED){
                MyApp.instance.p2pContainer.store.peerFlow.collect{ peers ->
                    peerAdapter.submitList(peers)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        p2pReceiver.also { p2pReceiver ->
            registerReceiver(
                p2pReceiver,
                p2pReceiver.intentFilter,
                RECEIVER_EXPORTED
            )
        }
    }

    override fun onPause() {
        super.onPause()
        p2pReceiver.also { p2pReceiver -> unregisterReceiver(p2pReceiver) }
    }

}