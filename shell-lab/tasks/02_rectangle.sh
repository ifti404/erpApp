#!/bin/bash
# Script 02: area and perimeter of a rectangle

read -p "Enter length : " length
read -p "Enter width  : " width

if ! [[ $length =~ ^[0-9]+$ ]] || ! [[ $width =~ ^[0-9]+$ ]]; then
    echo "Error: length and width must be positive whole numbers."
    exit 1
fi

area=$((length * width))
perimeter=$((2 * (length + width)))

echo "Area of the rectangle      : $area square units"
echo "Perimeter of the rectangle : $perimeter units"
