#!/bin/bash
# Script 11: check whether a number is positive, negative or zero

read -p "Enter an integer : " num

# make sure what was typed really is a whole number before comparing
if ! [[ $num =~ ^-?[0-9]+$ ]]; then
    echo "Error: that is not an integer."
    exit 1
fi

if [ "$num" -gt 0 ]; then
    echo "$num is a positive number."
elif [ "$num" -lt 0 ]; then
    echo "$num is a negative number."
else
    echo "$num is zero."
fi
