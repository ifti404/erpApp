#!/bin/bash
# Script 15: electricity bill with progressive slabs
# first 100 units -> 5 taka, 101-200 -> 7 taka, above 200 -> 10 taka
# each rate applies only to the units that fall inside its own slab

read -p "Enter units consumed : " units

if ! [[ $units =~ ^[0-9]+$ ]]; then
    echo "Error: units must be a whole number."
    exit 1
fi

if [ "$units" -le 100 ]; then
    bill=$((units * 5))
elif [ "$units" -le 200 ]; then
    bill=$((100 * 5 + (units - 100) * 7))
else
    bill=$((100 * 5 + 100 * 7 + (units - 200) * 10))
fi

echo "Units consumed : $units"
echo "Total bill     : Tk. $bill"
