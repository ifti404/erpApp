#!/bin/bash
# Script 03: simple interest, SI = (P * R * T) / 100

read -p "Enter principal amount (P) : " p
read -p "Enter annual rate in % (R) : " r
read -p "Enter time in years (T)    : " t

si=$(awk "BEGIN{printf \"%.2f\", ($p * $r * $t) / 100}")
amount=$(awk "BEGIN{printf \"%.2f\", $p + $si}")

echo "Simple Interest : $si"
echo "Total Amount    : $amount"
