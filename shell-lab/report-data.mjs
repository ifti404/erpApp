// Content for the lab report. Kept separate from the docx builder so the
// wording can be edited without touching the layout code.

export const objectives = [
    `The main aim of this lab was to get used to writing Bash scripts that take their values from the keyboard at run time instead of holding everything inside the script file.`,
    `A second aim was to practise the arithmetic operators the shell gives us, and also to find out where those operators stop being enough. That last part turned out to matter more than I expected.`,
    `To work with conditions properly, using if, elif and the relational operators, so the script can behave differently depending on what the user types.`,
    `To break a slightly bigger problem, like a salary or an electricity bill, into a few small arithmetic steps that can be checked one by one.`,
    `To print results in a form that a person can read, with labels next to the values and a fixed number of decimal places where fractions appear.`,
    `To practise running scripts from the terminal and reading the error messages that come up when an input is wrong.`,
];

export const principleNote = `Every problem was solved in its own file, and all fifteen files were kept in one folder so that each one could be run separately during the demonstration. The scripts were made executable with chmod +x first, then started as ./01_calc.sh and so on. Two small things were used throughout. Values that only need whole numbers are handled with $(( )) because it is the fastest and it needs no external program. Values that may have a fraction, such as a division result or a distance in miles, are passed to awk with printf, because $(( )) throws away everything after the decimal point. That single decision explains why awk shows up in so many of the scripts below.`;

export const tasks = [
    {
        n: 1,
        title: `Basic Arithmetic Calculator`,
        file: `01_calc.sh`,
        out: `01_calc.txt`,
        command: `./01_calc.sh`,
        input: `20 and 6`,
        description: [
            `This script takes two numbers and prints the result of addition, subtraction, multiplication, division and modulus between them. Division and modulus are not allowed to run when the second number is zero, so the script tests for that first and prints a message instead of crashing.`,
            `I also added a check on the input itself. If somebody types a letter by mistake, the script says so and stops, rather than letting awk print a confusing error a few lines later.`,
        ],
        explanation: [
            { code: `read -p "Enter first number  : " num1`, text: `reads one line from the keyboard. The -p flag prints the prompt without moving to a new line, so the value is typed on the same line as the question, and num1 stores whatever was entered.` },
            { code: `[[ $num1 =~ ^-?[0-9]+([.][0-9]+)?$ ]]`, text: `is a pattern match. It accepts an optional minus sign, one or more digits, and an optional decimal part. The exclamation mark in front flips the test, so an input that does not fit the pattern sends the script to the error message and out through exit 1.` },
            { code: `awk "BEGIN{printf \\"%.2f\\", $num1 + $num2}"`, text: `does the actual arithmetic. Bash on its own can only work with integers, so 20 divided by 6 would come out as 3 and the 0.33 would be lost. awk gives the real result and printf "%.2f" keeps exactly two digits after the point.` },
            { code: `[ "$(awk "BEGIN{print ($num2 == 0)}")" -eq 1 ]`, text: `is the zero test. A direct comparison like [ "$num2" -eq 0 ] would fail on an input such as 0.00, because the shell treats that as a decimal and not as an integer. awk compares the number itself and prints 1 or 0, and the shell tests that answer.` },
            { text: `The modulus is also done in awk. For two whole numbers it behaves the same as %, and for decimal input it still gives the remainder after the division, which is what the question asks for.` },
        ],
    },
    {
        n: 2,
        title: `Area and Perimeter of a Rectangle`,
        file: `02_rectangle.sh`,
        out: `02_rectangle.txt`,
        command: `./02_rectangle.sh`,
        input: `12 and 5`,
        description: [
            `This one reads a length and a width, then reports the area and the perimeter of the rectangle. The area is length times width, and the perimeter is twice the sum of the two sides.`,
        ],
        explanation: [
            { code: `^[0-9]+$`, text: `allows only digits. A negative side has no meaning for this problem, and a value like 12.5 would break the integer arithmetic further down, so both inputs are rejected early if they do not match.` },
            { code: `area=$((length * width))`, text: `multiplies the two variables. Inside double parentheses the names do not need a dollar sign, but writing $length is also accepted.` },
            { code: `perimeter=$((2 * (length + width)))`, text: `needs the inner brackets. Without them the shell would work out 2 * length first and then add the width, which gives the wrong number.` },
            { text: `The results are printed with the words square units and units because the problem does not give a real unit such as centimetres. Using the same unit for both answers would have been misleading, since one is an area and the other is a length.` },
        ],
    },
    {
        n: 3,
        title: `Simple Interest Calculation`,
        file: `03_simple_interest.sh`,
        out: `03_simple_interest.txt`,
        command: `./03_simple_interest.sh`,
        input: `25000, 7 and 3`,
        description: [
            `The script asks for the principal amount, the yearly interest rate and the time in years, then works out the simple interest with SI = (P x R x T) / 100. I added the total amount as a second line of output, because that is usually the number a person actually wants after seeing the interest.`,
        ],
        explanation: [
            { code: `read -p "Enter principal amount (P) : " p`, text: `takes the first of the three values. The short names p, r and t keep the formula readable, and each prompt says which letter of the formula it stands for.` },
            { code: `($p * $r * $t) / 100`, text: `is the formula from the question. The rate is typed as a plain number such as 7 and not as 0.07, so the dividing by 100 has to stay in the expression.` },
            { code: `printf "%.2f"`, text: `rounds the answer to two decimal places, since money is normally written that way. Without it awk would print something like 5250 instead of 5250.00.` },
            { code: `amount=$(awk "BEGIN{printf \\"%.2f\\", $p + $si}")`, text: `adds the interest back to the principal. I kept this as a separate step rather than putting it in the same awk call so both numbers are available for printing.` },
        ],
    },
    {
        n: 4,
        title: `Swap Two Numbers`,
        file: `04_swap.sh`,
        out: `04_swap.txt`,
        command: `./04_swap.sh`,
        input: `15 and 40`,
        description: [
            `Two numbers are read and printed, then swapped using a third variable, and printed again so the change is easy to see.`,
        ],
        explanation: [
            { code: `temp=$a`, text: `copies the first value into a spare variable. This step is the whole point of the exercise, because the next assignment overwrites a.` },
            { code: `a=$b`, text: `moves the second value into the first variable. At this moment the original value of a exists only inside temp.` },
            { code: `b=$temp`, text: `puts the saved value into b, and the swap is complete.` },
            { text: `The order of the three lines cannot be changed. If I wrote a=$b first, the old value of a would be gone, and the next line would copy the new value of b back into b, leaving both variables equal. I tried that version in the terminal before writing the final script, and both numbers came out as 40.` },
        ],
    },
    {
        n: 5,
        title: `Average of Three Numbers`,
        file: `05_average.sh`,
        out: `05_average.txt`,
        command: `./05_average.sh`,
        input: `12, 17 and 25`,
        description: [
            `Takes three numbers, adds them and prints the sum along with the average.`,
        ],
        explanation: [
            { code: `sum=$((x + y + z))`, text: `adds the three values. The sum of whole numbers is always whole, so plain shell arithmetic is safe here.` },
            { code: `avg=$(awk "BEGIN{printf \\"%.2f\\", $sum / 3}")`, text: `divides by three through awk. This matters more than it looks. With $((sum / 3)) the answer would be cut down to a whole number, so a sum of 55 would average 18 instead of 18.33, and the error would be invisible to anyone reading the output.` },
            { text: `Because printf always prints two decimal places, an average that happens to be whole still shows as 18.00. That is deliberate, so the format of the answer does not change from one run to the next.` },
        ],
    },
    {
        n: 6,
        title: `Convert Seconds into Hours, Minutes and Seconds`,
        file: `06_seconds.sh`,
        out: `06_seconds.txt`,
        command: `./06_seconds.sh`,
        input: `3675`,
        description: [
            `A duration in seconds is split into whole hours, the minutes left over, and the remaining seconds. The example given in the question, 3675 seconds, should give 1 hour, 1 minute and 15 seconds.`,
        ],
        explanation: [
            { code: `hours=$((total / 3600))`, text: `works out how many full hours fit in the total. One hour is 3600 seconds, and integer division drops the remainder on purpose, which is exactly what we want for whole hours.` },
            { code: `minutes=$(((total % 3600) / 60))`, text: `first removes the hours with the modulus, which leaves only the seconds that did not fill an hour, and then divides by 60 to turn those into minutes.` },
            { code: `seconds=$((total % 60))`, text: `keeps whatever is left below one minute.` },
            { text: `The modulus is the important operator in this task. If I had divided the total by 60 and then taken the remainder of that result, the leftover seconds from the hours part would have been counted twice, so the three outputs would not add back up to the starting number.` },
        ],
    },
    {
        n: 7,
        title: `Extract Digits from a Three-Digit Number`,
        file: `07_digits.sh`,
        out: `07_digits.txt`,
        command: `./07_digits.sh`,
        input: `527`,
        description: [
            `The program reads a three digit number and prints its hundreds, tens and units digits separately, as 5, 2 and 7 for the input 527.`,
        ],
        explanation: [
            { code: `^[0-9]{3}$`, text: `checks that the input is exactly three digits long. Anything shorter, such as 52, or longer, such as 5271, is refused. This also means a separate range test is not needed, because a three digit number starting with a digit can only be between 100 and 999.` },
            { code: `first=$((num / 100))`, text: `divides by 100. Since the remainder is discarded, 527 becomes 5.` },
            { code: `second=$(((num / 10) % 10))`, text: `drops the units digit by dividing by ten, which turns 527 into 52, and then the modulus picks up the last digit of that result, which is 2.` },
            { code: `third=$((num % 10))`, text: `takes the remainder after dividing by ten, which is always the last digit.` },
            { text: `The order of operations is the only trap here. Taking the modulus before the division would give the units digit twice, so the division has to happen first.` },
        ],
    },
    {
        n: 8,
        title: `Calculate Gross Salary`,
        file: `08_gross_salary.sh`,
        out: `08_gross_salary.txt`,
        command: `./08_gross_salary.sh`,
        input: `25000`,
        description: [
            `The basic salary is read and three allowances are added to it. House rent is 20 percent, medical is 10 percent and transport is 5 percent of the basic salary, and the gross salary is the basic salary plus all three.`,
        ],
        explanation: [
            { code: `hra=$(awk "BEGIN{printf \\"%.2f\\", $basic * 0.20}")`, text: `works out the house rent allowance. Percentages are written as decimals, so 20 percent becomes 0.20 and the multiplication stays simple.` },
            { text: `The medical and transport allowances follow the same pattern with 0.10 and 0.05. Making them three separate statements kept the script readable and let me print each allowance on its own line.` },
            { code: `gross=$(awk "BEGIN{printf \\"%.2f\\", $basic + $hra + $medical + $transport}")`, text: `adds everything together. In this case the gross salary is always 135 percent of the basic salary, but the script still adds the parts rather than multiplying by 1.35, because if the rates ever change only one line has to be edited.` },
            { text: `Printing the allowances before the total means a wrong answer can be traced immediately. If the gross salary looks wrong, the three lines above it show which rate is off.` },
        ],
    },
    {
        n: 9,
        title: `Convert Distance Units`,
        file: `09_distance.sh`,
        out: `09_distance.txt`,
        command: `./09_distance.sh`,
        input: `7.5`,
        description: [
            `A distance in kilometres is converted into metres, centimetres and miles using the three conversion factors given in the question: 1000, 100000 and 0.621371.`,
        ],
        explanation: [
            { text: `No input pattern is enforced in this script, unlike most of the others, because a distance can reasonably be written as 7.5. Blocking the decimal point would have made the script less useful.` },
            { code: `$km * 1000`, text: `gives metres and $km * 100000 gives centimetres. Both multiplications are done in awk so that a decimal kilometre value survives.` },
            { code: `printf "%.4f", $km * 0.621371`, text: `converts to miles. Four decimal places are used here instead of two because the conversion factor itself is long, and rounding the answer to two places would throw away more of the value than the question intends.` },
        ],
    },
    {
        n: 10,
        title: `Calculate Total and Average Marks`,
        file: `10_marks.sh`,
        out: `10_marks.txt`,
        command: `./10_marks.sh`,
        input: `85, 78, 92, 66 and 74`,
        description: [
            `Marks for five subjects are read one after another, then the total, average and percentage are printed. Each subject carries 100 marks, so the total is out of 500.`,
        ],
        explanation: [
            { code: `subjects=("Bangla" "English" "Mathematics" "Physics" "Chemistry")`, text: `creates an array of names. Keeping the names in a list means the prompt can name the subject that is being asked for, and the loop does not have to be written out five times.` },
            { code: `for subject in "\${subjects[@]}"`, text: `walks through the array. The quotes around the expansion keep each name as a single word, which matters as soon as a name contains a space.` },
            { code: `total=$((total + mark))`, text: `adds each mark as it is read. Starting total at zero before the loop is what makes the running addition work.` },
            { code: `[ "$mark" -gt 100 ]`, text: `rejects a mark above 100, and the pattern check in the line above it rejects anything that is not a number. Without these, a typo such as 850 would silently push the total above 500.` },
            { code: `percentage=$(awk "BEGIN{printf \\"%.2f\\", ($total / 500) * 100}")`, text: `turns the total into a percentage of the maximum. Because every subject is out of 100, this value ends up equal to the average, which is expected and not a mistake in the formula.` },
        ],
    },
    {
        n: 11,
        title: `Positive, Negative or Zero`,
        file: `11_sign.sh`,
        out: `11_sign.txt`,
        command: `./11_sign.sh`,
        input: `-42`,
        description: [
            `An integer is read and the script reports whether it is positive, negative or zero.`,
        ],
        explanation: [
            { code: `^-?[0-9]+$`, text: `allows a minus sign before the digits. This is needed here because a negative number is a perfectly valid input for this problem, and a digits only pattern would have rejected the very case the script is meant to detect.` },
            { code: `if [ "$num" -gt 0 ]`, text: `handles the positive case first. The variable is quoted so that an empty entry does not turn the test into a syntax error.` },
            { code: `elif [ "$num" -lt 0 ]`, text: `catches the negative case. Everything that is neither greater nor less than zero is left to the final else, which prints that the number is zero.` },
            { text: `An input of -0 passes through to the same else branch and is reported as zero, which is the right answer even though it looks odd on screen.` },
        ],
    },
    {
        n: 12,
        title: `Even or Odd Number`,
        file: `12_evenodd.sh`,
        out: `12_evenodd.txt`,
        command: `./12_evenodd.sh`,
        input: `37`,
        description: [
            `An integer is read and the script decides whether it is even or odd.`,
        ],
        explanation: [
            { code: `$((num % 2))`, text: `finds the remainder after dividing by two. An even number always leaves 0, and an odd number leaves 1.` },
            { code: `[ $((num % 2)) -eq 0 ]`, text: `compares that remainder with zero and prints the even message when they are equal. The other branch covers everything else.` },
            { text: `Negative numbers also behave correctly. In bash, -37 % 2 gives -1 rather than 1, and since -1 is still not zero, the script reports -37 as odd, which is right.` },
        ],
    },
    {
        n: 13,
        title: `Largest Among Three Numbers`,
        file: `13_largest.sh`,
        out: `13_largest.txt`,
        command: `./13_largest.sh`,
        input: `45, 82 and 82`,
        description: [
            `Three numbers are read and the largest one is printed. Since the question also asks about equal values, the script first checks whether all three are the same, and after finding the largest it also reports a tie when two of the numbers share that value.`,
        ],
        explanation: [
            { code: `if [ "$a" -eq "$b" ] && [ "$b" -eq "$c" ]`, text: `catches the case where all three inputs are identical. That case is handled separately because there is no single largest number to point at, and saying so is clearer than printing one of them.` },
            { code: `largest=$a`, text: `starts by assuming the first number is the largest. The two if blocks after it compare b and c against that value and replace it whenever a bigger one appears.` },
            { text: `Using two separate if statements instead of if and elif is deliberate. The second comparison has to run even when the first one already replaced the value, because c might still be bigger than the new largest.` },
            { code: `for value in "$a" "$b" "$c"`, text: `counts how many of the three inputs are equal to the largest. A count of two means there is a tie, and the script adds a short note so the output is not mistaken for a single winner.` },
        ],
    },
    {
        n: 14,
        title: `Student Grading System`,
        file: `14_grade.sh`,
        out: `14_grade.txt`,
        command: `./14_grade.sh`,
        input: `73`,
        description: [
            `Marks between 0 and 100 are read and converted into a letter grade using the table in the question. Anything outside that range, or anything that is not a number, is reported as invalid marks.`,
        ],
        explanation: [
            { code: `[ "$marks" -lt 0 ] || [ "$marks" -gt 100 ]`, text: `is the range check. The pattern test before it only proves the input is made of digits, so a value like 150 would pass that test and still need this second check. Both conditions lead to the same message.` },
            { code: `if [ "$marks" -ge 80 ]`, text: `starts from the highest band and works downwards, so the first condition that matches is the correct one.` },
            { text: `The order is what makes this work. If the script tested marks -ge 33 first, a mark of 85 would match that condition and come out as D, because the lower bands overlap with the higher ones. Testing from the top down means each mark is compared against the highest grade it could still earn.` },
            { code: `else grade="F"`, text: `takes care of 0 to 32, which is the only band left after all the others have been checked.` },
            { text: `The boundary values behave as the table says: 80 gives A+, 79 gives A, 33 gives D and 32 gives F. I checked those four by hand after the first run.` },
        ],
    },
    {
        n: 15,
        title: `Electricity Bill Calculation`,
        file: `15_bill.sh`,
        out: `15_bill.txt`,
        command: `./15_bill.sh`,
        input: `275`,
        description: [
            `Units consumed are read and the bill is calculated with progressive slabs. The first 100 units cost 5 taka each, the next 100 cost 7 taka each, and everything above 200 costs 10 taka per unit. Each rate applies only to the units inside its own slab, so the bill is not simply the total units multiplied by one rate.`,
        ],
        explanation: [
            { code: `if [ "$units" -le 100 ]`, text: `handles the simple case where every unit falls in the cheapest slab, so the bill is just units times five.` },
            { code: `bill=$((100 * 5 + (units - 100) * 7))`, text: `covers 101 to 200 units. The first hundred are charged at the old rate, and only the units after the first hundred are multiplied by seven.` },
            { code: `bill=$((100 * 5 + 100 * 7 + (units - 200) * 10))`, text: `is the branch for anything above 200. Both lower slabs are added in full at their own rates, and only the extra units take the ten taka rate.` },
            { text: `For 275 units the bill comes to 500 + 700 + 750, which is 1950 taka. The tempting mistake is to multiply 275 by 10, and that would charge the first two hundred units twice as much as they should be.` },
            { text: `The pattern check at the top refuses decimals, because units are counted in whole numbers and a fractional unit would make the slab arithmetic ambiguous.` },
        ],
    },
];

export const conclusion = [
    `All fifteen problems were solved as separate scripts and each one was run from the terminal with more than one set of inputs before it was written up. The parts that took the longest were not the conditions but the arithmetic, and the reason is that the shell is much more limited with numbers than it first appears. Working out that $(( )) silently cuts off decimals changed how several of the scripts were written, and from the average problem onwards any calculation that could produce a fraction was handed to awk.`,
    `The conditional problems turned out to depend on small details rather than on the structure of if and elif. In the grading task the order of the bands was the whole answer, and in the largest number task a second if was needed instead of an elif. The modular arithmetic problems were easier once I pictured the number being cut apart, first by division and then by remainder, and the seconds converter became simple the moment I removed the hours before touching the minutes.`,
    `The electricity bill was the one where a wrong answer was still believable. Multiplying everything by the last rate gives a number, but not the right one, and the only way to catch it was to compute one bill by hand and compare. That habit, of checking a script against a calculation done on paper, was probably the most useful thing I took from the lab.`,
    `I also ended up adding input checks to most scripts. They were not required by any of the questions, but a script that keeps going after a bad input prints a result that looks correct and is not, which is worse than stopping with an error message.`,
];
