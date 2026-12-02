#!/bin/bash
# Script 07: pull out the hundreds, tens and units digit of a three digit number

read -p "Enter a three digit number : " num

if ! [[ $num =~ ^[0-9]{3}$ ]]; then
    echo "Error: please enter a number between 100 and 999."
    exit 1
fi

first=$((num / 100))
second=$(((num / 10) % 10))
third=$((num % 10))

echo "Number       : $num"
echo "First digit  : $first"
echo "Second digit : $second"
echo "Third digit  : $third"
