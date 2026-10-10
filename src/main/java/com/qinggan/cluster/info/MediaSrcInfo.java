package com.qinggan.cluster.info;

import android.os.Parcel;
import android.os.Parcelable;

/* Copied from the head unit firmware: package and parcel layout must match com.qinggan.cluster. */
public final class MediaSrcInfo implements Parcelable {
    public static final Parcelable.Creator<MediaSrcInfo> CREATOR = new Parcelable.Creator<MediaSrcInfo>() { // from class: com.qinggan.cluster.info.MediaSrcInfo.1
        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public MediaSrcInfo[] newArray(int i) {
            return new MediaSrcInfo[i];
        }

        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public MediaSrcInfo createFromParcel(Parcel parcel) {
            MediaSrcInfo mediaSrcInfo = new MediaSrcInfo();
            mediaSrcInfo.srcType = (MediaSrcType) parcel.readParcelable(MediaSrcType.class.getClassLoader());
            mediaSrcInfo.mediaType = (MediaType) parcel.readParcelable(MediaType.class.getClassLoader());
            mediaSrcInfo.frequency = parcel.readFloat();
            mediaSrcInfo.mediaState = (MediaState) parcel.readParcelable(MediaState.class.getClassLoader());
            mediaSrcInfo.songName = parcel.readString();
            mediaSrcInfo.artist = parcel.readString();
            mediaSrcInfo.albumName = parcel.readString();
            return mediaSrcInfo;
        }
    };
    String albumName;
    String artist;
    float frequency;
    MediaState mediaState;
    MediaType mediaType;
    String songName;
    MediaSrcType srcType;

    @Override // android.os.Parcelable
    public int describeContents() {
        return 0;
    }

    public MediaSrcInfo() {
    }

    public String getSongName() {
        return this.songName;
    }

    public void setSongName(String str) {
        this.songName = str;
    }

    public String getArtist() {
        return this.artist;
    }

    public void setArtist(String str) {
        this.artist = str;
    }

    public String getAlbumName() {
        return this.albumName;
    }

    public void setAlbumName(String str) {
        this.albumName = str;
    }

    public MediaState getMediaState() {
        return this.mediaState;
    }

    public void setMediaState(MediaState mediaState) {
        this.mediaState = mediaState;
    }

    public MediaSrcInfo(MediaSrcType mediaSrcType) {
        this.srcType = mediaSrcType;
    }

    public MediaSrcType getSrcType() {
        return this.srcType;
    }

    public void setSrcType(MediaSrcType mediaSrcType) {
        this.srcType = mediaSrcType;
    }

    public MediaType getMediaType() {
        return this.mediaType;
    }

    public void setMediaType(MediaType mediaType) {
        this.mediaType = mediaType;
    }

    public float getFrequency() {
        return this.frequency;
    }

    public void setFrequency(float f) {
        this.frequency = f;
    }

    @Override // android.os.Parcelable
    public void writeToParcel(Parcel parcel, int i) {
        parcel.writeParcelable(this.srcType, i);
        parcel.writeParcelable(this.mediaType, i);
        parcel.writeFloat(this.frequency);
        parcel.writeParcelable(this.mediaState, i);
        parcel.writeString(this.songName);
        parcel.writeString(this.artist);
        parcel.writeString(this.albumName);
    }

    public String toString() {
        return "MediaSrcInfo{srcType=" + this.srcType + ", mediaType=" + this.mediaType + ", frequency=" + this.frequency + ", mediaState" + this.mediaState + ",songName" + this.songName + ",artist" + this.artist + ",albumName" + this.albumName + '}';
    }
}
