#!/bin/bash
# Script 05: sum and average of three numbers

read -p "Enter first number  : " x
read -p "Enter second number : " y
read -p "Enter third number  : " z

sum=$((x + y + z))
# awk is used here because bash division drops everything after the decimal point
avg=$(awk "BEGIN{printf \"%.2f\", $sum / 3}")

echo "Sum     : $sum"
echo "Average : $avg"
