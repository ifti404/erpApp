#!/bin/bash
# Script 12: even or odd

read -p "Enter an integer : " num

if ! [[ $num =~ ^-?[0-9]+$ ]]; then
    echo "Error: that is not an integer."
    exit 1
fi

# remainder after dividing by 2 decides it, and % works for negatives too
if [ $((num % 2)) -eq 0 ]; then
    echo "$num is an even number."
else
    echo "$num is an odd number."
fi
