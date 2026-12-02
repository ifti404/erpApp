#!/bin/bash
# Script 14: grading system
# 80-100 A+, 70-79 A, 60-69 A-, 50-59 B, 40-49 C, 33-39 D, 0-32 F

read -p "Enter marks (0-100) : " marks

if ! [[ $marks =~ ^[0-9]+$ ]] || [ "$marks" -lt 0 ] || [ "$marks" -gt 100 ]; then
    echo "Invalid Marks"
    exit 1
fi

if [ "$marks" -ge 80 ]; then
    grade="A+"
elif [ "$marks" -ge 70 ]; then
    grade="A"
elif [ "$marks" -ge 60 ]; then
    grade="A-"
elif [ "$marks" -ge 50 ]; then
    grade="B"
elif [ "$marks" -ge 40 ]; then
    grade="C"
elif [ "$marks" -ge 33 ]; then
    grade="D"
else
    grade="F"
fi

echo "Marks : $marks"
echo "Grade : $grade"
