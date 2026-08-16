/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.viewmodel

import android.os.Parcel
import android.os.Parcelable
import androidx.databinding.BaseObservable
import androidx.databinding.Bindable
import com.wireguard.android.BR
import com.wireguard.android.ondemand.OnDemandSettings
import com.wireguard.android.ondemand.SsidMatcher

class OnDemandProxy : BaseObservable, Parcelable {

    @get:Bindable
    var enabled: Boolean = false
        set(value) {
            field = value
            notifyPropertyChanged(BR.enabled)
        }

    @get:Bindable
    var disconnectOnMobile: Boolean = false
        set(value) {
            field = value
            notifyPropertyChanged(BR.disconnectOnMobile)
        }

    @get:Bindable
    var disconnectOnTrustedWifi: Boolean = false
        set(value) {
            field = value
            notifyPropertyChanged(BR.disconnectOnTrustedWifi)
        }

    @get:Bindable
    var trustedWifiSsids: String = ""
        set(value) {
            field = value
            notifyPropertyChanged(BR.trustedWifiSsids)
        }

    constructor()

    private constructor(parcel: Parcel) {
        enabled = parcel.readInt() != 0
        disconnectOnMobile = parcel.readInt() != 0
        disconnectOnTrustedWifi = parcel.readInt() != 0
        trustedWifiSsids = parcel.readString() ?: ""
    }

    /**
     * Validates and converts this proxy to an [OnDemandSettings] instance.
     *
     * Uses [SsidMatcher.parseAndValidate] to validate the comma-separated
     * [trustedWifiSsids] string. If validation fails, an [IllegalArgumentException] is thrown.
     */
    @Throws(IllegalArgumentException::class)
    fun resolve(): OnDemandSettings {
        val ssidList = if (trustedWifiSsids.isBlank()) {
            emptyList()
        } else {
            SsidMatcher.parseAndValidate(trustedWifiSsids).getOrThrow()
        }
        return OnDemandSettings(
            enabled = enabled,
            disconnectOnMobile = disconnectOnMobile,
            disconnectOnTrustedWifi = disconnectOnTrustedWifi,
            trustedWifiSsids = ssidList
        )
    }

    override fun describeContents() = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeInt(if (enabled) 1 else 0)
        dest.writeInt(if (disconnectOnMobile) 1 else 0)
        dest.writeInt(if (disconnectOnTrustedWifi) 1 else 0)
        dest.writeString(trustedWifiSsids)
    }

    private class OnDemandProxyCreator : Parcelable.Creator<OnDemandProxy> {
        override fun createFromParcel(parcel: Parcel): OnDemandProxy {
            return OnDemandProxy(parcel)
        }

        override fun newArray(size: Int): Array<OnDemandProxy?> {
            return arrayOfNulls(size)
        }
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<OnDemandProxy> = OnDemandProxyCreator()

        fun from(settings: OnDemandSettings): OnDemandProxy {
            val proxy = OnDemandProxy()
            proxy.enabled = settings.enabled
            proxy.disconnectOnMobile = settings.disconnectOnMobile
            proxy.disconnectOnTrustedWifi = settings.disconnectOnTrustedWifi
            proxy.trustedWifiSsids = settings.trustedWifiSsids.joinToString(", ")
            return proxy
        }
    }
}
