@echo off
rem Installs Voboost Cluster Media and grants access to media sessions.
rem Usage: scripts\install.bat [path\to\apk]
setlocal
rem adb.exe next to this script is used if there is no adb in PATH
set PATH=%PATH%;%~dp0
set APK=%~1
rem APK next to this script (copied together), otherwise the build output
if "%APK%"=="" if exist "%~dp0voboost-cluster-media-debug.apk" set APK=%~dp0voboost-cluster-media-debug.apk
if "%APK%"=="" set APK=%~dp0..\build\outputs\apk\debug\voboost-cluster-media-debug.apk
if not exist "%APK%" (
    echo APK not found: %APK%
    goto :error
)

adb get-state >nul 2>&1 || (
    echo No device: connect the head unit over adb
    goto :error
)

echo Installing %APK%
adb install -r "%APK%" || goto :error

echo Granting media session access (notification listener)
adb shell cmd notification allow_listener ru.voboost.clustermedia/ru.voboost.clustermedia.media.MediaListenerService || goto :error
adb shell settings get secure enabled_notification_listeners | findstr /c:"ru.voboost.clustermedia" >nul || (
    echo Media access was not granted
    goto :error
)

rem Replaces the list on purpose: the stock com.qinggan.visiblesay service is listed but accessibility is off,
rem keeping it in the list would start it together with ours. Other Voboost services (voboost-dock) are kept
echo Enabling navigation screen reader (accessibility service)
adb shell "s=ru.voboost.clustermedia/ru.voboost.clustermedia.navi.ScreenNaviService; for o in $(settings get secure enabled_accessibility_services | tr ':' ' '); do case $o in ru.voboost.clustermedia/*) ;; ru.voboost.*) s=$s:$o ;; esac; done; settings put secure enabled_accessibility_services $s" || goto :error
adb shell settings put secure accessibility_enabled 1 || goto :error

rem Usage events tell whether the navigation app is running before moving it to the cluster
echo Granting usage access
adb shell appops set ru.voboost.clustermedia GET_USAGE_STATS allow || goto :error

rem Full 1920x720 on the cluster navigation display: the app is cut by the side panels but looks best
rem (narrowing experiments: docs/CLUSTER.md). Display ids change when the cluster service restarts
echo Resetting the cluster navigation display size
adb shell "id=$(dumpsys display | grep -o 'Cluster-Navi-Display., displayId [0-9]*' | head -1 | grep -o '[0-9]*$'); [ $id ] && wm size reset -d $id || echo Cluster navigation display not found, skipped"

rem A firmware update resets the Baidu map user agreement and the launcher map card asks to accept it
echo Accepting the navigation user agreement
adb push "%~dp0accept-navi-agreement.sh" /data/local/tmp/accept-navi-agreement.sh >nul || goto :error
adb shell sh /data/local/tmp/accept-navi-agreement.sh || goto :error
adb shell rm /data/local/tmp/accept-navi-agreement.sh

echo Done. Reboot the head unit if the map card still asks to accept the agreement.
echo Optional config override:
echo   adb push config.json /storage/emulated/0/Android/data/ru.voboost.clustermedia/files/config.json
exit /b 0

:error
echo Failed
exit /b 1
