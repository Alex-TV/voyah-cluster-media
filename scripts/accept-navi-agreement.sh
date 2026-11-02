#!/system/bin/sh
# Marks the Baidu map (DuerOS, com.baidu.naviauto) user agreement as accepted, run as root.
# A firmware update resets it and the launcher map card shows "accept the user agreement".
# DuerOS UserAgreementUtil.isNeedSignUserAgreement() reads shared_prefs/navi.xml:
# map_user_is_check_user_agreement=false -> must sign; map_user_is_login=true -> no need to sign.
pkg=com.baidu.naviauto
dir=/data/user/0/$pkg/shared_prefs
prefs=$dir/navi.xml

[ -d /data/user/0/$pkg ] || { echo "$pkg not installed, skipped"; exit 0; }

# DuerOS rewrites its prefs from memory: stop it before editing
am force-stop $pkg
mkdir -p $dir
owner=$(stat -c %u:%g /data/user/0/$pkg)

tmp=$prefs.tmp
if [ -f $prefs ]; then
    grep -v -e 'name="map_user_is_check_user_agreement"' -e 'name="map_user_is_login"' -e '</map>' $prefs > $tmp
else
    echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>" > $tmp
    echo '<map>' >> $tmp
fi
echo '    <boolean name="map_user_is_check_user_agreement" value="true" />' >> $tmp
echo '    <boolean name="map_user_is_login" value="true" />' >> $tmp
echo '</map>' >> $tmp
mv $tmp $prefs

chown $owner $dir $prefs
chmod 771 $dir
chmod 660 $prefs
restorecon -R $dir
echo "Navigation user agreement accepted"
