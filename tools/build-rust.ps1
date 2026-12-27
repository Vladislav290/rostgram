# Builds the native part: for the phone, and with -Tests also for this computer, where its tests run.
param([switch]$Tests, [string]$Ndk = $env:ANDROID_NDK_HOME)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
if (-not $Ndk) {
	$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
	$Ndk = (Get-ChildItem "$sdk\ndk" -Directory | Sort-Object { [version]$_.Name } | Select-Object -Last 1).FullName
}
$system = if ($IsWindows) { 'windows-x86_64' } elseif ($IsMacOS) { 'darwin-x86_64' } else { 'linux-x86_64' }
$end = if ($IsWindows) { '.cmd' } else { '' }
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = Join-Path $Ndk "toolchains/llvm/prebuilt/$system/bin/aarch64-linux-android31-clang$end"
# Android 15 can use memory pages of 16 KB; the remaps keep the build path (the home folder) out of the library,
# which otherwise shows up in the panic messages of the dependencies.
$cargoHome = if ($env:CARGO_HOME) { $env:CARGO_HOME } else { Join-Path $HOME '.cargo' }
$flags = "-C link-arg=-Wl,-z,max-page-size=16384 --remap-path-prefix=$cargoHome=cargo --remap-path-prefix=$((Resolve-Path "$root/rust").Path)=rost"
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS = $flags

Push-Location "$root/rust"
try {
	if ($Tests) {
		cargo test --locked
		if ($LASTEXITCODE) { throw 'the tests of the native part failed' }
		cargo build --locked
		if ($LASTEXITCODE) { throw 'the native part was not built for this computer' }
	}
	cargo build --locked --release --target aarch64-linux-android
	if ($LASTEXITCODE) { throw 'the native part was not built for the phone' }
	$to = "$root/app/src/main/jniLibs/arm64-v8a"
	New-Item -ItemType Directory -Force $to | Out-Null
	Copy-Item target/aarch64-linux-android/release/librost.so $to
	"librost.so $([int]((Get-Item "$to/librost.so").Length / 1KB)) KB"
} finally { Pop-Location }
