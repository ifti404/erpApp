// Builds the lab report as a .docx using the text in report-data.mjs,
// the real script files in tasks/, and the captured output in outputs/.

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
    Document,
    Packer,
    Paragraph,
    TextRun,
    AlignmentType,
    Table,
    TableRow,
    TableCell,
    WidthType,
    BorderStyle,
    TableLayoutType,
    PageNumber,
    Footer,
    HeadingLevel,
} from 'docx';
import { objectives, principleNote, tasks, conclusion } from './report-data.mjs';

const here = path.dirname(fileURLToPath(import.meta.url));
const BODY = 'Times New Roman';
const MONO = 'Consolas';

const thin = { style: BorderStyle.SINGLE, size: 4, color: 'C9C9C9' };
const none = { style: BorderStyle.NONE, size: 0, color: 'FFFFFF' };
const dashed = { style: BorderStyle.DASHED, size: 6, color: 'A6A6A6' };

function para(text, opts = {}) {
    return new Paragraph({
        children: [new TextRun({ text, font: BODY, size: opts.size ?? 24, bold: opts.bold, italics: opts.italics, color: opts.color })],
        alignment: opts.align ?? AlignmentType.JUSTIFIED,
        spacing: opts.spacing ?? { line: 336, after: 140 },
        pageBreakBefore: opts.pageBreakBefore,
    });
}

function label(text) {
    return new Paragraph({
        keepNext: true,
        spacing: { before: 200, after: 80 },
        children: [new TextRun({ text, font: BODY, size: 21, bold: true, color: '404040' })],
    });
}

function h1(text, first = false) {
    return new Paragraph({
        text,
        heading: HeadingLevel.HEADING_1,
        pageBreakBefore: !first,
        spacing: { before: 240, after: 240 },
        keepNext: true,
    });
}

function h2(text) {
    return new Paragraph({
        text,
        heading: HeadingLevel.HEADING_2,
        spacing: { before: 320, after: 120 },
        keepNext: true,
    });
}

function block(text, fill, borderColor) {
    const lines = text.replace(/\s+$/, '').split('\n');
    const b = { style: BorderStyle.SINGLE, size: 4, color: borderColor ?? 'C9C9C9' };
    return new Table({
        width: { size: 100, type: WidthType.PERCENTAGE },
        layout: TableLayoutType.FIXED,
        borders: { top: b, bottom: b, left: b, right: b, insideHorizontal: none, insideVertical: none },
        rows: [
            new TableRow({
                children: [
                    new TableCell({
                        width: { size: 100, type: WidthType.PERCENTAGE },
                        shading: { fill },
                        margins: { top: 120, bottom: 120, left: 160, right: 160 },
                        children: lines.map(
                            (line) =>
                                new Paragraph({
                                    spacing: { line: 230, before: 0, after: 0 },
                                    children: [new TextRun({ text: line.length ? line : ' ', font: MONO, size: 18 })],
                                }),
                        ),
                    }),
                ],
            }),
        ],
    });
}

function placeholder(name) {
    const cell = (children) =>
        new TableCell({
            width: { size: 100, type: WidthType.PERCENTAGE },
            shading: { fill: 'FCFCFC' },
            margins: { top: 200, bottom: 200, left: 160, right: 160 },
            children,
        });

    return new Table({
        width: { size: 100, type: WidthType.PERCENTAGE },
        layout: TableLayoutType.FIXED,
        borders: { top: dashed, bottom: dashed, left: dashed, right: dashed, insideHorizontal: none, insideVertical: none },
        rows: [
            new TableRow({
                children: [
                    cell([
                        new Paragraph({
                            alignment: AlignmentType.CENTER,
                            spacing: { before: 600, after: 120 },
                            children: [new TextRun({ text: `[ SCREENSHOT: ./${name} ]`, font: BODY, size: 22, bold: true, color: '6E6E6E' })],
                        }),
                        new Paragraph({
                            alignment: AlignmentType.CENTER,
                            spacing: { after: 700 },
                            children: [new TextRun({ text: 'command line and its output, captured from the terminal', font: BODY, size: 18, italics: true, color: '8C8C8C' })],
                        }),
                    ]),
                ],
            }),
        ],
    });
}

function spacer(after = 160) {
    return new Paragraph({ spacing: { before: 0, after }, children: [] });
}

function read(file) {
    return fs.readFileSync(path.join(here, file), 'utf8');
}

const children = [];

// --- Title block (the cover page is added separately) ---
children.push(
    new Paragraph({
        alignment: AlignmentType.CENTER,
        spacing: { before: 1200, after: 80 },
        children: [new TextRun({ text: 'Operating Systems Lab', font: BODY, size: 26, bold: true, color: '404040', allCaps: true, characterSpacing: 40 })],
    }),
    new Paragraph({
        alignment: AlignmentType.CENTER,
        spacing: { after: 120 },
        children: [new TextRun({ text: 'Shell Programming Practice Problems', font: BODY, size: 44, bold: true })],
    }),
    new Paragraph({
        alignment: AlignmentType.CENTER,
        spacing: { after: 400 },
        border: { bottom: { style: BorderStyle.SINGLE, size: 8, color: '808080', space: 6 } },
        children: [new TextRun({ text: 'Bash scripting, fifteen solved tasks with scripts and outputs', font: BODY, size: 22, italics: true, color: '555555' })],
    }),
);

// --- 1. Lab Objectives ---
children.push(h1('1.  Lab Objectives', true));
objectives.forEach((o) => children.push(para(o)));

// --- 2. Task Descriptions and Solutions ---
children.push(h1('2.  Task Descriptions and Solutions'));
children.push(
    para(
        `The fifteen problems are taken in the order of the question paper and each one has its own script file. For every task this section gives a short statement of what the problem asks for, followed by the complete script that solves it. The running commentary on the individual lines is kept for the next section so that the code is not broken up by long explanations.`,
    ),
);

for (const t of tasks) {
    children.push(h2(`2.${t.n}  ${t.title}`));
    children.push(label('Task description'));
    t.description.forEach((d) => children.push(para(d)));
    children.push(label(`Script (${t.file})`));
    children.push(block(read(path.join('tasks', t.file)), 'F5F5F5'));
    children.push(spacer());
}

// --- 3. Shell Commands and Scripts with Explanations ---
children.push(h1('3.  Shell Commands and Scripts with Explanations'));
children.push(para(principleNote));
children.push(
    para(
        `Each script begins with #!/bin/bash so the kernel knows which interpreter to use, and every prompt is produced by read -p rather than by a separate echo followed by read. The explanations below follow the order of the lines in each file and cover the statements that carry the logic.`,
    ),
);

for (const t of tasks) {
    children.push(h2(`3.${t.n}  ${t.title}`));
    for (const e of t.explanation) {
        const runs = [];
        if (e.code) {
            runs.push(new TextRun({ text: e.code, font: MONO, size: 19, color: '1F3864' }));
            runs.push(new TextRun({ text: '   ', font: BODY, size: 24 }));
        }
        runs.push(new TextRun({ text: e.text, font: BODY, size: 24 }));
        children.push(
            new Paragraph({
                children: runs,
                bullet: { level: 0 },
                alignment: AlignmentType.JUSTIFIED,
                spacing: { line: 320, after: 120 },
            }),
        );
    }
}

// --- 4. Execution Screenshots and Outputs ---
children.push(h1('4.  Execution Screenshots and Outputs'));
children.push(
    para(
        `Every script was executed in the terminal after being made executable. The command used to start each one is written above its screenshot, and the text under each screenshot is the output that the program printed for the input shown in the task description.`,
    ),
);

for (const t of tasks) {
    children.push(h2(`4.${t.n}  ${t.title}`));
    children.push(label(`Command: ./${t.file}   (input: ${t.input})`));
    children.push(placeholder(t.file));
    children.push(spacer(60));
    children.push(label('Output'));
    children.push(block(read(path.join('outputs', t.out)), 'F8F8F8', 'D5D5D5'));
    children.push(spacer());
}

// --- 5. Conclusion ---
children.push(h1('5.  Conclusion'));
conclusion.forEach((c) => children.push(para(c)));

const doc = new Document({
    creator: '',
    title: 'Shell Programming Practice Problems - Lab Report',
    description: 'Operating Systems Lab report on Bash shell scripting',
    styles: {
        default: {
            document: {
                run: { font: BODY, size: 24 },
                paragraph: { spacing: { line: 336, after: 140 } },
            },
            heading1: {
                run: { font: BODY, size: 32, bold: true, color: '000000' },
                paragraph: { spacing: { before: 240, after: 240 }, line: 336 },
            },
            heading2: {
                run: { font: BODY, size: 26, bold: true, color: '1F1F1F' },
                paragraph: { spacing: { before: 320, after: 120 }, line: 320 },
            },
        },
    },
    sections: [
        {
            properties: {
                page: {
                    size: { width: 11906, height: 16838 },
                    margin: { top: 1134, right: 1134, bottom: 1134, left: 1276 },
                },
            },
            footers: {
                default: new Footer({
                    children: [
                        new Paragraph({
                            alignment: AlignmentType.CENTER,
                            children: [new TextRun({ children: [PageNumber.CURRENT], font: BODY, size: 20, color: '666666' })],
                        }),
                    ],
                }),
            },
            children,
        },
    ],
});

const target = path.join(here, 'Shell_Programming_Lab_Report.docx');
const buffer = await Packer.toBuffer(doc);
fs.writeFileSync(target, buffer);
console.log(`written ${target} (${(buffer.length / 1024).toFixed(1)} KB)`);
