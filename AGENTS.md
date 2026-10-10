# Voboost Cluster Media Code Style (CRITICAL)

## Global
- This project follows ALL common rules from ../voboost-codestyle/AGENTS.md

## Commands
- `./gradlew assembleDebug`: Build APK (NEVER use installDebug)
- `./gradlew testDebugUnitTest`: Run unit tests

## Project Structure
- Application code: `src/main/java/ru/voboost/clustermedia/`
- Firmware parcel copies (do not change layout): `src/main/java/com/qinggan/cluster/info/`
- Bundled config: `src/main/assets/config.json`

## Safety
- ClusterClient must never call requestExtractLog, requestUpgrade, switchToRecoveryMode,
  restoreFactory, factoryUpgrade or requestFactoryMode of the cluster service
