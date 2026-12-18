package com.cleaner.root

import android.os.Parcel
import android.os.Parcelable

data class RootEnvInfo(
    val uid: Int,
    val pid: Int,
    val mountNsId: String,
    val initMountNsId: String,
    val canReadDataMedia: Boolean,
    val canReadDataData: Boolean,
    val suVersion: String,
    val isKsu: Boolean,
    val isMagisk: Boolean,
    val isApatch: Boolean
) : Parcelable {

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeInt(uid)
        dest.writeInt(pid)
        dest.writeString(mountNsId)
        dest.writeString(initMountNsId)
        dest.writeInt(if (canReadDataMedia) 1 else 0)
        dest.writeInt(if (canReadDataData) 1 else 0)
        dest.writeString(suVersion)
        dest.writeInt(if (isKsu) 1 else 0)
        dest.writeInt(if (isMagisk) 1 else 0)
        dest.writeInt(if (isApatch) 1 else 0)
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<RootEnvInfo> = object : Parcelable.Creator<RootEnvInfo> {
            override fun createFromParcel(source: Parcel): RootEnvInfo {
                return RootEnvInfo(
                    uid = source.readInt(),
                    pid = source.readInt(),
                    mountNsId = source.readString().orEmpty(),
                    initMountNsId = source.readString().orEmpty(),
                    canReadDataMedia = source.readInt() != 0,
                    canReadDataData = source.readInt() != 0,
                    suVersion = source.readString().orEmpty(),
                    isKsu = source.readInt() != 0,
                    isMagisk = source.readInt() != 0,
                    isApatch = source.readInt() != 0
                )
            }

            override fun newArray(size: Int): Array<RootEnvInfo?> = arrayOfNulls(size)
        }
    }
}
