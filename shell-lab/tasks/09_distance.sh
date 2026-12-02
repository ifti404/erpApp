#!/bin/bash
# Script 09: kilometre to metre, centimetre and mile
# 1 km = 1000 m, 1 km = 100000 cm, 1 km = 0.621371 miles

read -p "Enter distance in kilometres : " km

meter=$(awk "BEGIN{printf \"%.2f\", $km * 1000}")
cm=$(awk "BEGIN{printf \"%.2f\", $km * 100000}")
mile=$(awk "BEGIN{printf \"%.4f\", $km * 0.621371}")

echo "Distance in metres      : $meter m"
echo "Distance in centimetres : $cm cm"
echo "Distance in miles       : $mile miles"
