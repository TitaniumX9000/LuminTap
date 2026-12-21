package moe.shizuku.api

import android.os.IBinder
import android.os.Parcel
import android.os.Parcelable

class BinderContainer : Parcelable {
    var binder: IBinder? = null

    constructor(binder: IBinder?) {
        this.binder = binder
    }

    override fun describeContents(): Int {
        return 0
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeStrongBinder(this.binder)
    }

    protected constructor(`in`: Parcel) {
        this.binder = `in`.readStrongBinder()
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<BinderContainer> =
            object : Parcelable.Creator<BinderContainer> {
                override fun createFromParcel(source: Parcel): BinderContainer {
                    return BinderContainer(source)
                }

                override fun newArray(size: Int): Array<BinderContainer?> {
                    return arrayOfNulls<moe.shizuku.api.BinderContainer>(size)
                }
            }
    }
}
