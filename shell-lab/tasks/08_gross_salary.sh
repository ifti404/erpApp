#!/bin/bash
# Script 08: gross salary from basic salary
# house rent 20%, medical 10%, transport 5%

read -p "Enter basic salary : " basic

hra=$(awk "BEGIN{printf \"%.2f\", $basic * 0.20}")
medical=$(awk "BEGIN{printf \"%.2f\", $basic * 0.10}")
transport=$(awk "BEGIN{printf \"%.2f\", $basic * 0.05}")
gross=$(awk "BEGIN{printf \"%.2f\", $basic + $hra + $medical + $transport}")

echo "Basic Salary          : $basic"
echo "House Rent Allowance  : $hra"
echo "Medical Allowance     : $medical"
echo "Transport Allowance   : $transport"
echo "------------------------------"
echo "Gross Salary          : $gross"
