#!/bin/bash
# Script 13: largest of three numbers, including the equal case

read -p "Enter first number  : " a
read -p "Enter second number : " b
read -p "Enter third number  : " c

if [ "$a" -eq "$b" ] && [ "$b" -eq "$c" ]; then
    echo "All three numbers are equal ($a)."
    exit 0
fi

largest=$a
if [ "$b" -gt "$largest" ]; then
    largest=$b
fi
if [ "$c" -gt "$largest" ]; then
    largest=$c
fi

echo "Largest number : $largest"

# count how many inputs reached the largest value, so a tie is reported too
count=0
for value in "$a" "$b" "$c"; do
    if [ "$value" -eq "$largest" ]; then
        count=$((count + 1))
    fi
done

if [ "$count" -eq 2 ]; then
    echo "Note: two of the numbers are equal and both are the largest."
fi
