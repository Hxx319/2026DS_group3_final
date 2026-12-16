#!/bin/sh
# 下載農業部「動物認領養」開放資料的備份，放到 final/src/main/resources/opendata/。
# 要在台灣的網路上執行（例如自己的電腦）。主機在國外（Render）連不上開放資料時，程式會改用這份備份。
# 用法：在專案最上層執行  sh tools/opendata-snapshot.sh
set -u
API='https://data.moa.gov.tw/Service/OpenData/TransService.aspx?UnitId=QcbUEzN6E6DL&$top=100'
OUT="final/src/main/resources/opendata"
mkdir -p "$OUT"
ok=0; fail=0

get() {   # $1 網址  $2 檔名
  tmp="$OUT/.$2.tmp"
  if curl -s --max-time 40 "$1" -o "$tmp" && [ "$(head -c 1 "$tmp")" = "[" ] && [ "$(wc -c < "$tmp")" -gt 10 ]; then
    mv "$tmp" "$OUT/$2"; ok=$((ok + 1)); echo "OK   $2 ($(wc -c < "$OUT/$2") bytes)"
  else
    rm -f "$tmp"; fail=$((fail + 1)); echo "失敗 $2"
  fi
}

get "$API" all.json
for code in 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23; do
  get "$API&animal_area_pkid=$code" "area-$code.json"
  sleep 1      # 每次間隔 1 秒，不要一下子對政府網站送太多請求
done
echo "完成：成功 $ok 個，失敗 $fail 個（失敗的可以再執行一次）"
