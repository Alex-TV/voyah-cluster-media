package com.qinggan.cluster.info;

import android.os.Parcel;
import android.os.Parcelable;

/* Copied from the head unit firmware: package and parcel layout must match com.qinggan.cluster. */
public enum MediaSrcType implements Parcelable {
    OFF(0),
    FM(1),
    AM(2),
    Disc(3),
    TV(4),
    Navi(5),
    Phone(6),
    IPod(7),
    AUX(8),
    USB(9),
    SD(10),
    DVBT(11),
    A2DP(12),
    Other(13),
    CDC(14),
    Network(36),
    QQ(37),
    IPDALink(38),
    NetworkMusic(39),
    NetworkRadio(40),
    USB2(41),
    USB1_DISMISS(42),
    USB2_DISMISS(43),
    A2DP_DISMISS(44),
    XMLY(45);

    public static final Parcelable.Creator<MediaSrcType> CREATOR = new Parcelable.Creator<MediaSrcType>() { // from class: com.qinggan.cluster.info.MediaSrcType.1
        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public MediaSrcType createFromParcel(Parcel parcel) {
            MediaSrcType mediaSrcType = MediaSrcType.values()[parcel.readInt()];
            mediaSrcType.value = parcel.readInt();
            return mediaSrcType;
        }

        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public MediaSrcType[] newArray(int i) {
            return new MediaSrcType[i];
        }
    };
    int value;

    @Override // android.os.Parcelable
    public int describeContents() {
        return 0;
    }

    MediaSrcType(int i) {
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
