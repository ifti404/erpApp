#!/bin/bash
# Script 10: total, average and percentage of five subjects, each out of 100

subjects=("Bangla" "English" "Mathematics" "Physics" "Chemistry")
total=0

for subject in "${subjects[@]}"; do
    read -p "Enter marks for $subject (out of 100) : " mark

    if ! [[ $mark =~ ^[0-9]+$ ]] || [ "$mark" -gt 100 ]; then
        echo "Error: marks for $subject must be between 0 and 100."
        exit 1
    fi

    total=$((total + mark))
done

# average and percentage come out the same here because each subject is out of 100
average=$(awk "BEGIN{printf \"%.2f\", $total / 5}")
percentage=$(awk "BEGIN{printf \"%.2f\", ($total / 500) * 100}")

echo "--------------------------------"
echo "Total marks : $total out of 500"
echo "Average     : $average"
echo "Percentage  : $percentage %"
