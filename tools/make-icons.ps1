# Draws the pack of icons: one sprout, many colours. Run again after a change here, the results are in the repository.
$res = "$PSScriptRoot\..\app\src\main\res"
$ns = 'xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108"'
$stem = 'M54.4,79C53.2,70 53.4,64 56,56'
$right = 'M54,58C54,42.4 62.3,33 78.5,33C78.5,49.7 69.6,58 54,58Z'
$left = 'M54,66.4C54,55 45.7,47.7 30.6,47.7C30.6,60.2 39.4,66.4 54,66.4Z'
# name: three colours of the background, stem and right leaf, left leaf. "line" draws only the outline.
$icons = [ordered]@{
	mono     = 'FFFFFF', 'F3F3F3', 'E4E4E4', '111111', '4A4A4A', ''
	amoled   = '000000', '000000', '000000', '4DFFA6', '4DFFA6', 'line'
	midnight = '24407A', '14254F', '0A1330', 'FFFFFF', 'A9C4FF', ''
	iris     = '9B7BFF', '6A45D9', '3E2296', 'FFFFFF', 'DCCFFF', ''
	sunset   = 'FFB25B', 'FF6F61', 'C83E78', 'FFFFFF', 'FFE3C2', ''
	sea      = '39D5D0', '1290B5', '0B4F8A', 'FFFFFF', 'BFF4F0', ''
	cherry   = 'FF6B7D', 'D7263D', '7D0F2A', 'FFFFFF', 'FFD0D6', ''
	gold     = '1C1A14', '0E0D0A', '000000', 'F5C95B', 'B98A2B', ''
	rainbow  = '141414', '0A0A0A', '000000', 'rainbow', 'rainbow', ''
}
function Write-Text($path, $text) { [IO.File]::WriteAllText($path, $text.Replace("`r`n", "`n") + "`n") }
$stops = '0 FF3B5C', '0.25 FF9F1C', '0.45 F7E733', '0.62 2EE66B', '0.8 1FD6FF', '1 D63BFF' | ForEach-Object { $at, $color = $_ -split ' '; "<item android:offset=`"$at`" android:color=`"#FF$color`" />" }
function Get-Ramp($what) { "<aapt:attr name=`"android:$what`"><gradient android:type=`"linear`" android:startX=`"30`" android:startY=`"70`" android:endX=`"80`" android:endY=`"34`">$($stops -join '')</gradient></aapt:attr>" }

foreach ($name in $icons.Keys) {
	$a, $b, $c, $front, $second, $kind = $icons[$name]
	Write-Text "$res\drawable\ic_back_$name.xml" @"
<?xml version="1.0" encoding="utf-8"?>
<vector $ns>
    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient android:type="linear" android:startX="10" android:startY="0" android:endX="98" android:endY="108">
                <item android:offset="0" android:color="#FF$a" />
                <item android:offset="0.55" android:color="#FF$b" />
                <item android:offset="1" android:color="#FF$c" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
"@
	$paths = if ($front -eq 'rainbow') {
		"<path android:pathData=`"$stem`" android:strokeWidth=`"5`" android:strokeLineCap=`"round`">$(Get-Ramp 'strokeColor')</path>"
		foreach ($leaf in $right, $left) { "<path android:pathData=`"$leaf`">$(Get-Ramp 'fillColor')</path>" }
	} elseif ($kind -eq 'line') {
		foreach ($line in $stem, $right, $left) { "<path android:pathData=`"$line`" android:strokeColor=`"#FF$front`" android:strokeWidth=`"2.6`" android:strokeLineCap=`"round`" android:strokeLineJoin=`"round`" />" }
	} else {
		"<path android:pathData=`"$stem`" android:strokeColor=`"#FF$front`" android:strokeWidth=`"5`" android:strokeLineCap=`"round`" />"
		"<path android:pathData=`"$right`" android:fillColor=`"#FF$front`" />"
		"<path android:pathData=`"$left`" android:fillColor=`"#FF$second`" />"
	}
	Write-Text "$res\drawable\ic_front_$name.xml" "<?xml version=`"1.0`" encoding=`"utf-8`"?>`n<vector $ns>`n    <group android:translateY=`"-3`">`n        $($paths -join "`n        ")`n    </group>`n</vector>"
	Write-Text "$res\mipmap-anydpi-v26\ic_launcher_$name.xml" @"
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_back_$name" />
    <foreground android:drawable="@drawable/ic_front_$name" />
    <monochrome android:drawable="@drawable/ic_mono" />
</adaptive-icon>
"@
}
"$($icons.Count) icons"
