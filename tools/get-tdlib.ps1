# Brings TDLib, the official library of Telegram, in the build that Telegram X uses. Every file is checked.
# To build TDLib yourself instead, see https://github.com/tdlib/td/tree/master/example/android
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
# tdlib/td@61f2c63, 25 December 2026
$commit = 'afd13bda64ece32d62e6fd55e0bde9e7f9fce465'
$java = 'tdlib/src/main/java/org/drinkless/tdlib'
$libs = 'tdlib/src/main/jniLibs/arm64-v8a'
$raw = "https://raw.githubusercontent.com/TGX-Android/tdlib/$commit"
$media = "https://media.githubusercontent.com/media/TGX-Android/tdlib/$commit"
$files = @(
	@("$raw/src/main/java/org/drinkless/tdlib/TdApi.java", "$java/TdApi.java", '4B6F5A5EBF02364DE9D9E44C1777463D549E339BF1529DD0CF6A70859E85F3F1'),
	@("$raw/src/main/java/org/drinkless/tdlib/Client.java", "$java/Client.java", '644FCBA4FA6DDA9CEB90F52DF18B74F02CE0C454B41225C4DE23016F84BCC25E'),
	@("$media/src/main/libs/30.0.16248370/android-29/arm64-v8a/libtdjni.so", "$libs/libtdjni.so", '86DCBE9F554926CD881D236CF41A1162223AE53143DFF2850F2E7DCD2E0CFFDA'),
	@("$media/openssl/30.0.16248370/android-29/arm64-v8a/lib/libcryptox.so", "$libs/libcryptox.so", '118EE0FF5FBAF1524932C3CE8626BCE2497164AD73F89C0D9CF05E8813E85C19'),
	@("$media/openssl/30.0.16248370/android-29/arm64-v8a/lib/libsslx.so", "$libs/libsslx.so", '494E9200BC64AE3989E9C394279FFAE80F162F520A22ABF22D475C9537D4C27D')
)
foreach ($file in $files) {
	$to = Join-Path $root $file[1]
	New-Item -ItemType Directory -Force (Split-Path $to) | Out-Null
	if (-not (Test-Path $to) -or (Get-FileHash $to).Hash -ne $file[2]) {
		Invoke-WebRequest $file[0] -OutFile $to -MaximumRetryCount 4 -RetryIntervalSec 5
	}
	if ((Get-FileHash $to).Hash -ne $file[2]) { Remove-Item $to; throw "wrong hash of $($file[1])" }
	"ok $($file[1])"
}

# TDLib was linked with the C++ library of NDK 30; the ones of older NDKs lack a function it calls.
$to = Join-Path $root "$libs/libc++_shared.so"
$hash = '7466ED097631A564ED6BFF0B47768CAA76BF03270D2047B5A65C03F497B824DF'
if (-not (Test-Path $to) -or (Get-FileHash $to).Hash -ne $hash) {
	$python = if ($IsWindows) { 'py' } else { 'python3' }
	& $python "$PSScriptRoot/ndk-file.py" 30.0.16248370 'sysroot/usr/lib/aarch64-linux-android/libc++_shared.so' $to
	if ($LASTEXITCODE) { throw 'could not get libc++_shared.so' }
}
if ((Get-FileHash $to).Hash -ne $hash) { Remove-Item $to; throw 'wrong hash of libc++_shared.so' }
"ok $libs/libc++_shared.so"