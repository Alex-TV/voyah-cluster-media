package com.qinggan.cluster.info;

import android.os.Parcel;
import android.os.Parcelable;

/* Copied from the head unit firmware: package and parcel layout must match com.qinggan.cluster. */
public enum MediaState implements Parcelable {
    CLEAN(0),
    PLAY(1),
    PAUSE(2),
    STOP(3);

    public static final Parcelable.Creator<MediaState> CREATOR = new Parcelable.Creator<MediaState>() { // from class: com.qinggan.cluster.info.MediaState.1
        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public MediaState createFromParcel(Parcel parcel) {
            MediaState mediaState = MediaState.values()[parcel.readInt()];
            mediaState.value = parcel.readInt();
            return mediaState;
        }

        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public MediaState[] newArray(int i) {
            return new MediaState[i];
        }
    };
    int value;

    @Override // android.os.Parcelable
    public int describeContents() {
        return 0;
    }

    MediaState(int i) {
        this.value = i;
    }

    public int getValue() {
        return this.value;
    }

    @Override // android.os.Parcelable
    public void writeToParcel(Parcel parcel, int i) {
        parcel.writeInt(ordinal());
        parcel.writeInt(this.value);
    }
}
