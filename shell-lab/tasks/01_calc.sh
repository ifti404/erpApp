#!/bin/bash
# Script 01: basic arithmetic calculator
# Reads two numbers, prints + - * / % and refuses to divide by zero.

read -p "Enter first number  : " num1
read -p "Enter second number : " num2

# reject anything that is not a number, otherwise awk prints ugly errors later
if ! [[ $num1 =~ ^-?[0-9]+([.][0-9]+)?$ ]] || ! [[ $num2 =~ ^-?[0-9]+([.][0-9]+)?$ ]]; then
    echo "Error: both inputs must be numeric."
    exit 1
fi

# $(( )) only handles integers, so awk is used to keep the decimal part
echo "Addition       : $(awk "BEGIN{printf \"%.2f\", $num1 + $num2}")"
echo "Subtraction    : $(awk "BEGIN{printf \"%.2f\", $num1 - $num2}")"
echo "Multiplication : $(awk "BEGIN{printf \"%.2f\", $num1 * $num2}")"

if [ "$(awk "BEGIN{print ($num2 == 0)}")" -eq 1 ]; then
    echo "Division       : not possible, second number is zero"
    echo "Modulus        : not possible, second number is zero"
else
    echo "Division       : $(awk "BEGIN{printf \"%.2f\", $num1 / $num2}")"
    echo "Modulus        : $(awk "BEGIN{printf \"%.2f\", $num1 % $num2}")"
fi
