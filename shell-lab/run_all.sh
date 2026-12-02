#!/bin/bash
# Runs every task script with a fixed sample input and stores the raw output.
cd "$(dirname "$0")" || exit 1
mkdir -p outputs

run() {
    local script=$1
    local input=$2
    local out=outputs/"${script%.sh}.txt"
    printf '%b' "$input" | bash "tasks/$script" > "$out" 2>&1
    echo "== $script (exit $?) =="
    cat "$out"
    echo
}

run 01_calc.sh '20\n6\n'
run 02_rectangle.sh '12\n5\n'
run 03_simple_interest.sh '25000\n7\n3\n'
run 04_swap.sh '15\n40\n'
run 05_average.sh '12\n17\n25\n'
run 06_seconds.sh '3675\n'
run 07_digits.sh '527\n'
run 08_gross_salary.sh '25000\n'
run 09_distance.sh '7.5\n'
run 10_marks.sh '85\n78\n92\n66\n74\n'
run 11_sign.sh '-42\n'
run 12_evenodd.sh '37\n'
run 13_largest.sh '45\n82\n82\n'
run 14_grade.sh '73\n'
run 15_bill.sh '275\n'
