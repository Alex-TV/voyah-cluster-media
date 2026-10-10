package com.qinggan.cluster.info;

import android.os.Parcel;
import android.os.Parcelable;

/* Copied from the head unit firmware: package and parcel layout must match com.qinggan.cluster. */
public enum MediaType implements Parcelable {
    Tuner(1),
    SimpleAudio(16),
    EnhancedAudio(17),
    IPod(18),
    LocalVideo(32),
    DVD(33),
    OtherVideo(34),
    Aux(48),
    Phone(64);

    public static final Parcelable.Creator<MediaType> CREATOR = new Parcelable.Creator<MediaType>() { // from class: com.qinggan.cluster.info.MediaType.1
        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public MediaType createFromParcel(Parcel parcel) {
            MediaType mediaType = MediaType.values()[parcel.readInt()];
            mediaType.value = parcel.readInt();
            return mediaType;
        }

        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public MediaType[] newArray(int i) {
            return new MediaType[i];
        }
    };
    int value;

    @Override // android.os.Parcelable
    public int describeContents() {
        return 0;
    }

    MediaType(int i) {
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
