#!/usr/bin/env bash
# Yeni sürüm yayınla:  bash yayinla.sh <versionCode> <versionName> "<notlar (\n ile satır)>" [--yukle]
#   örn: bash yayinla.sh 3 1.2 "Sohbet içi arama\nHata düzeltmeleri" --yukle
# Adımlar: test + derle → imza/sürüm doğrula → site/notification/ içine APK + surum.json → (--yukle) FTP → canlıda doğrula.
# Telefonlar surum.json'u okur; bu yüzden APK önce, surum.json EN SON yüklenir.
set -euo pipefail
KOD=${1:?versionCode}; AD=${2:?versionName}; NOTLAR=${3:-}; YUKLE=${4:-}
KOK="$(cd "$(dirname "$0")" && pwd)"
SITE="$KOK/site/notification"
ADRES="https://selimoguz.com.tr/notification"
SDK=/c/Users/seloo/dev/android/sdk/build-tools/35.0.0
export JAVA_HOME='C:\Users\seloo\dev\android\jdk-17.0.21.1+2'
# Kalıcı anahtarın parmak izi: başka anahtarla imzalı APK telefondakinin üzerine kurulamaz.
IMZA=5bcd77257ef433865d09da805940a446f6f7d068377d0524d6e4cc65b0e82909
FTP_BILGI='C:\Users\seloo\dev\anahtarlar\notification-ftp.txt'   # 1. satır kullanıcı, 2. satır parola

[[ "$KOD" =~ ^[0-9]+$ ]] || { echo "versionCode sayı olmalı"; exit 1; }
if [ -f "$SITE/surum.json" ]; then
  ESKI=$(grep -oE '"versionCode": *[0-9]+' "$SITE/surum.json" | grep -oE '[0-9]+$' || echo 0)
  [ "$KOD" -ge "$ESKI" ] || { echo "versionCode ($KOD) yayındakinden ($ESKI) küçük olamaz"; exit 1; }
fi

bash "$KOK/derle.sh" testDebugUnitTest assembleRelease -PsurumKodu="$KOD" -PsurumAdi="$AD"
APK=/c/Users/seloo/dev/bildirim-build/app/build/outputs/apk/release/app-release.apk

"$SDK/aapt.exe" dump badging "$APK" | grep -q "^package: name='com.flaxon.bildirim' versionCode='$KOD' versionName='$AD'" \
  || { echo "APK sürümü beklenen değil"; exit 1; }
"$SDK/apksigner.bat" verify --print-certs "$APK" | grep -q "certificate SHA-256 digest: $IMZA" \
  || { echo "APK kalıcı anahtarla imzalı değil!"; exit 1; }

AD_APK="BildirimGecmisi-$AD.apk"
mkdir -p "$SITE"
cp "$APK" "$SITE/$AD_APK"
SHA=$(sha256sum "$SITE/$AD_APK" | cut -d' ' -f1)
BOYUT=$(stat -c %s "$SITE/$AD_APK")
PY="$KOK/../.venv/Scripts/python.exe"
"$PY" -I -c 'import json,sys; k,a,u,s,b,n,t=sys.argv[1:]; print(json.dumps({"versionCode":int(k),"versionName":a,"apk":u,"sha256":s,"boyut":int(b),"notlar":n.replace("\\n","\n"),"tarih":t},ensure_ascii=False,indent=1))' \
  "$KOD" "$AD" "$ADRES/$AD_APK" "$SHA" "$BOYUT" "$NOTLAR" "$(date +%F)" > "$SITE/surum.json"
echo "Hazır: $SITE/$AD_APK ($BOYUT bayt, $SHA)"
cat "$SITE/surum.json"

[ "$YUKLE" = "--yukle" ] || { echo "Yüklemek için sonuna --yukle ekleyin."; exit 0; }
[ -f "$FTP_BILGI" ] || { echo "FTP bilgisi yok: $FTP_BILGI"; exit 1; }
U=$(sed -n 1p "$FTP_BILGI" | tr -d '\r'); P=$(sed -n 2p "$FTP_BILGI" | tr -d '\r')
yukle() { curl -sS -k --ssl-reqd --retry 3 --max-time 300 -u "$U:$P" -T "$SITE/$1" "ftp://ftp.selimoguz.com.tr/$1"; echo "yüklendi: $1"; }
yukle "$AD_APK"
yukle index.html
yukle surum.json   # en son

# Canlıda doğrula (Cloudflare önbelleğini atlamak için ?t=)
CANLI=$(curl -sS "$ADRES/surum.json?t=$(date +%s)")
echo "$CANLI" | grep -q "\"sha256\": \"$SHA\"" || { echo "UYARI: canlı surum.json yeni değil"; exit 1; }
curl -sS "$ADRES/$AD_APK?t=$(date +%s)" -o "$KOK/build-dogrula.apk"
[ "$(sha256sum "$KOK/build-dogrula.apk" | cut -d' ' -f1)" = "$SHA" ] || { echo "UYARI: canlı APK hash tutmuyor"; exit 1; }
rm -f "$KOK/build-dogrula.apk"
echo "YAYINDA: $ADRES/ ($AD)"
