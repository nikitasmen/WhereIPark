# nix-shell, then: gradle testDebugUnitTest assembleDebug
let
  pkgs = import <nixpkgs> {
    config = { allowUnfree = true; android_sdk.accept_license = true; };
  };
  android = pkgs.androidenv.composeAndroidPackages {
    platformVersions = [ "35" ];
    # 34.0.0: AGP 8.7's default build-tools; the Nix store SDK is read-only, so Gradle can't fetch it itself.
    buildToolsVersions = [ "34.0.0" "35.0.0" ];
    includeEmulator = false;
  };
  sdk = "${android.androidsdk}/libexec/android-sdk";
in
pkgs.mkShell {
  packages = [ pkgs.jdk17 pkgs.gradle android.androidsdk ];
  ANDROID_HOME = sdk;
  ANDROID_SDK_ROOT = sdk;
  # Gradle's downloaded aapt2 is a generic Linux binary that NixOS can't run; use the SDK's patched one.
  GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${sdk}/build-tools/35.0.0/aapt2";
}
