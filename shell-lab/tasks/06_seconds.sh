#!/bin/bash
# Script 06: convert a duration in seconds to hours, minutes and seconds

read -p "Enter duration in seconds : " total

if ! [[ $total =~ ^[0-9]+$ ]]; then
    echo "Error: enter a whole number of seconds."
    exit 1
fi

hours=$((total / 3600))
minutes=$(((total % 3600) / 60))
seconds=$((total % 60))

echo "Hours   : $hours"
echo "Minutes : $minutes"
echo "Seconds : $seconds"
