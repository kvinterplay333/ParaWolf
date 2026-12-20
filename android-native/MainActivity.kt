package com.parawolf.app

import com.getcapacitor.BridgeActivity

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        registerPlugin(ParaWolfPlugin::class.java)
        super.onCreate(savedInstanceState)
    }
}
