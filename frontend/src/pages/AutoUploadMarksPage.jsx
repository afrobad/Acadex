import { useEffect, useMemo, useRef, useState } from 'react';
import {
    ArrowDownToLine,
    ArrowRight,
    BadgeCheck,
    BookOpen,
    Check,
    CheckCircle2,
    ChevronDown,
    CircleAlert,
    CloudUpload,
    Download,
    FileCheck2,
    FileSpreadsheet,
    FileText,
    GraduationCap,
    Info,
    Layers3,
    RefreshCw,
    ShieldCheck,
    Sparkles,
    Users,
    X,
} from 'lucide-react';
import { apiRequest } from '../services/api';
import '../styles/autoUploadMarks.css';

const TERMS = ['Fall 2026', 'Spring 2027', 'Summer 2027', 'Fall 2027'];

const THEORY_ASSESSMENTS = [
    { key: 'quiz_1', label: 'Quiz 1', shortLabel: 'Quiz 1', max: 15, includedInTotal: false },
    { key: 'quiz_2', label: 'Quiz 2', shortLabel: 'Quiz 2', max: 15, includedInTotal: false },
    { key: 'quiz_3', label: 'Quiz 3', shortLabel: 'Quiz 3', max: 15, includedInTotal: false },
    {
        key: 'quiz_average',
        label: 'Quiz Average',
        headerLabel: 'Quiz Average',
        shortLabel: 'Quiz Avg.',
        max: 15,
        derived: true,
        sourceKeys: ['quiz_1', 'quiz_2', 'quiz_3'],
    },
    { key: 'midterm', label: 'Midterm', shortLabel: 'Midterm', max: 25 },
    { key: 'final', label: 'Final exam', shortLabel: 'Final', max: 40 },
    { key: 'assignment', label: 'Assignment', shortLabel: 'Assignment', max: 5 },
    { key: 'presentation', label: 'Presentation', shortLabel: 'Presentation', max: 8 },
    { key: 'attendance', label: 'Attendance', shortLabel: 'Attendance', max: 7 },
];

const LAB_ASSESSMENTS = [
    { key: 'lab_assessment_1', label: 'Lab Assessment 1', shortLabel: 'Assessment 1', max: 15, includedInTotal: false },
    { key: 'lab_assessment_2', label: 'Lab Assessment 2', shortLabel: 'Assessment 2', max: 15, includedInTotal: false },
    { key: 'lab_assessment_3', label: 'Lab Assessment 3', shortLabel: 'Assessment 3', max: 15, includedInTotal: false },
    {
        key: 'lab_assessment_average',
        label: 'Lab Assessments Average',
        headerLabel: 'Lab Assessment Average',
        shortLabel: 'Assess. avg.',
        max: 15,
        derived: true,
        sourceKeys: ['lab_assessment_1', 'lab_assessment_2', 'lab_assessment_3'],
    },
    { key: 'lab_performance', label: 'Lab Performance', shortLabel: 'Performance', max: 25 },
    { key: 'attendance', label: 'Lab Attendance', shortLabel: 'Attendance', max: 10 },
    { key: 'lab_report', label: 'Lab Report', shortLabel: 'Lab Report', max: 10 },
    { key: 'lab_final', label: 'Lab Final', shortLabel: 'Lab Final', max: 40 },
];

const DEPARTMENT_GROUPS = [
    {
        label: 'Faculty of Science and Information Technology',
        departments: [
            { value: 'cse', label: 'Computer Science & Engineering (CSE)', aliases: ['CSE', 'Computer Science and Engineering', 'Computer Science'] },
            { value: 'swe', label: 'Software Engineering (SWE)', aliases: ['SWE', 'Software Engineering'] },
            { value: 'cis', label: 'Computing & Information System (CIS)', aliases: ['CIS', 'Computing and Information System', 'Computing and Information Systems'] },
            { value: 'mct', label: 'Multimedia & Creative Technology (MCT)', aliases: ['MCT', 'Multimedia and Creative Technology'] },
            { value: 'itm', label: 'Information Technology & Management (ITM)', aliases: ['ITM', 'Information Technology and Management'] },
            { value: 'rme', label: 'Robotics and Mechatronics Engineering', aliases: ['Robotics and Mechatronics Engineering', 'Robotics and Mechatronics'] },
            { value: 'aide', label: 'Artificial Intelligence and Data Engineering (AIDE)', aliases: ['AIDE', 'Artificial Intelligence and Data Engineering'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Engineering & Technology',
        departments: [
            { value: 'eee', label: 'Electrical & Electronic Engineering (EEE)', aliases: ['EEE', 'Electrical and Electronic Engineering'] },
            { value: 'ice', label: 'Information and Communication Engineering (ICE)', aliases: ['ICE', 'Information and Communication Engineering'] },
            { value: 'textile', label: 'Textile Engineering', aliases: ['Textile Engineering'] },
            { value: 'civil', label: 'Civil Engineering', aliases: ['Civil Engineering'] },
            { value: 'architecture', label: 'Architecture', aliases: ['Architecture'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Business & Entrepreneurship',
        departments: [
            { value: 'business', label: 'Business Administration (BBA/MBA)', aliases: ['Business Administration', 'BBA', 'MBA'] },
            { value: 'management', label: 'Management', aliases: ['Management'] },
            { value: 'accounting', label: 'Accounting', aliases: ['Accounting'] },
            { value: 'finance', label: 'Finance & Banking', aliases: ['Finance and Banking', 'Finance'] },
            { value: 'marketing', label: 'Marketing', aliases: ['Marketing'] },
            { value: 'innovation', label: 'Innovation & Entrepreneurship', aliases: ['Innovation and Entrepreneurship'] },
            { value: 'real-estate', label: 'Real Estate', aliases: ['Real Estate'] },
            { value: 'tourism', label: 'Tourism & Hospitality Management', aliases: ['Tourism and Hospitality Management'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Health and Life Sciences',
        departments: [
            { value: 'pharmacy', label: 'Pharmacy', aliases: ['Pharmacy'] },
            { value: 'public-health', label: 'Public Health', aliases: ['Public Health'] },
            { value: 'nfe', label: 'Nutrition and Food Engineering (NFE)', aliases: ['NFE', 'Nutrition and Food Engineering'] },
            { value: 'geb', label: 'Genetic Engineering and Biotechnology', aliases: ['Genetic Engineering and Biotechnology'] },
            { value: 'esdm', label: 'Environmental Science and Disaster Management (ESDM)', aliases: ['ESDM', 'Environmental Science and Disaster Management'] },
            { value: 'pess', label: 'Physical Education & Sports Science (PESS)', aliases: ['PESS', 'Physical Education and Sports Science'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Humanities & Social Sciences',
        departments: [
            { value: 'english', label: 'English', aliases: ['English'] },
            { value: 'law', label: 'Law', aliases: ['Law'] },
            { value: 'journalism', label: 'Journalism', aliases: ['Journalism'] },
            { value: 'media', label: 'Media and Communication', aliases: ['Media and Communication', 'Journalism, Media and Communication'] },
            { value: 'development', label: 'Development Studies', aliases: ['Development Studies'] },
            { value: 'library-science', label: 'Information Science and Library Management', aliases: ['Information Science and Library Management'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Agriculture Sciences',
        departments: [
            { value: 'agriculture', label: 'Agricultural Science', aliases: ['Agricultural Science', 'Agriculture'] },
            { value: 'fisheries', label: 'Fisheries', aliases: ['Fisheries'] },
        ],
    },
];

const DEPARTMENTS = DEPARTMENT_GROUPS.flatMap(({ departments }) => departments);

function getAssessmentColumns(scope, isLab) {
    const assessments = isLab ? LAB_ASSESSMENTS : THEORY_ASSESSMENTS;
    return scope === 'all'
        ? assessments
        : assessments.filter(({ key }) => key === scope);
}

function seededScore(index, assessmentIndex, max) {
    return Math.min(max, Math.round(max * (0.62 + ((index * 17 + assessmentIndex * 11) % 34) / 100)));
}

function averageAssessmentValues(values, assessment) {
    const scores = assessment.sourceKeys.map((key) => values[key]).filter((value) => value !== '' && value != null);
    return scores.length
        ? Math.round((scores.reduce((sum, score) => sum + Number(score), 0) / scores.length) * 10) / 10
        : '';
}

function createInitialMarks(roster, assessments) {
    return Object.fromEntries(
        roster.map((student, index) => {
            const values = {};
            assessments.forEach((assessment, assessmentIndex) => {
                if (!assessment.derived) {
                    values[assessment.key] = seededScore(index, assessmentIndex, assessment.max);
                }
            });
            assessments.filter(({ derived }) => derived).forEach((assessment) => {
                values[assessment.key] = averageAssessmentValues(values, assessment);
            });
            return [student.id, values];
        }),
    );
}

function normalizeDepartment(value) {
    return String(value ?? '').toLowerCase().replace(/[^a-z0-9]/g, '');
}

function matchesDepartment(assignment, department) {
    const candidate = normalizeDepartment(assignment.department);
    return department.aliases.some((alias) => candidate.includes(normalizeDepartment(alias)));
}

function batchNumber(value) {
    return String(value ?? '').match(/\d+/)?.[0] ?? String(value ?? '').trim();
}

function termParts(term) {
    const match = String(term).match(/^(Fall|Spring|Summer)\s+(\d{4})$/);
    return match ? { semester: match[1], year: match[2] } : null;
}

function toHeader(value) {
    const header = String(value ?? '')
        .trim()
        .toLowerCase()
        .replace(/[\s-]+/g, '_')
        .replace(/[^\w]/g, '');

    if (['studentid', 'id', 'student_no', 'student_number'].includes(header)) {
        return 'student_id';
    }

    if (['name', 'student', 'full_name', 'student_full_name'].includes(header)) {
        return 'student_name';
    }

    return header;
}

function escapeRegex(value) {
    return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function parseCsv(text) {
    const rows = [];
    let row = [];
    let value = '';
    let quoted = false;

    for (let index = 0; index < text.length; index += 1) {
        const character = text[index];

        if (character === '"' && quoted && text[index + 1] === '"') {
            value += '"';
            index += 1;
        } else if (character === '"') {
            quoted = !quoted;
        } else if (character === ',' && !quoted) {
            row.push(value.trim());
            value = '';
        } else if ((character === '\n' || character === '\r') && !quoted) {
            if (character === '\r' && text[index + 1] === '\n') index += 1;
            row.push(value.trim());
            if (row.some((cell) => cell !== '')) rows.push(row);
            row = [];
            value = '';
        } else {
            value += character;
        }
    }

    row.push(value.trim());
    if (row.some((cell) => cell !== '')) rows.push(row);
    return rows;
}

function parseMatrix(matrix, scope, roster, isLab) {
    const headers = matrix[0]?.map(toHeader) ?? [];
    const idIndex = headers.indexOf('student_id');
    const columns = getAssessmentColumns(scope, isLab);
    const indexes = columns.map(({ key }) => headers.indexOf(key));
    const assessments = getAssessmentColumns('all', isLab);

    if (idIndex < 0) {
        throw new Error('The Student ID column is missing. Download the matching template and try again.');
    }

    if (indexes.every((index) => index < 0)) {
        const label = assessments.find(({ key }) => key === scope)?.label ?? 'assessment';
        throw new Error(`No ${scope === 'all' ? 'assessment' : label} mark columns were found.`);
    }

    const rosterById = new Map(roster.map((student) => [student.id.toLowerCase(), student]));
    const seen = new Set();
    const records = [];
    const issues = [];

    matrix.slice(1).forEach((cells, rowIndex) => {
        const id = String(cells[idIndex] ?? '').trim();
        if (!id) return;

        const student = rosterById.get(id.toLowerCase());
        if (!student) {
            issues.push(`Row ${rowIndex + 2}: ${id} is not enrolled in this section.`);
            return;
        }
        if (seen.has(student.id)) {
            issues.push(`Row ${rowIndex + 2}: ${student.id} appears more than once.`);
            return;
        }
        seen.add(student.id);

        const values = Object.fromEntries(assessments.map(({ key }) => [key, '']));
        let hasScore = false;
        let invalid = false;

        columns.forEach((assessment, index) => {
            if (assessment.derived) return;
            const cellIndex = indexes[index];
            if (cellIndex < 0) return;

            const rawValue = String(cells[cellIndex] ?? '').trim();
            if (!rawValue) return;

            const score = Number(rawValue);
            if (!Number.isFinite(score) || score < 0 || score > assessment.max) {
                issues.push(`Row ${rowIndex + 2}: ${assessment.label} must be between 0 and ${assessment.max}.`);
                invalid = true;
                return;
            }

            values[assessment.key] = score;
            hasScore = true;
        });

        if (scope === 'all') {
            const average = assessments.find(({ derived }) => derived);
            values[average.key] = averageAssessmentValues(values, average);
        }

        if (!hasScore && !invalid) {
            issues.push(`Row ${rowIndex + 2}: enter at least one mark for ${student.id}.`);
            return;
        }
        if (!invalid) records.push({ ...student, values });
    });

    return { records, issues };
}

async function matrixFromFile(file, scope, roster, isLab) {
    const extension = file.name.split('.').pop()?.toLowerCase();

    if (extension === 'xlsx') {
        const { default: ExcelJS } = await import('exceljs');
        const workbook = new ExcelJS.Workbook();
        await workbook.xlsx.load(await file.arrayBuffer());
        const sheet = workbook.worksheets[0];
        if (!sheet) throw new Error('The workbook does not contain a worksheet.');
        return sheet.getSheetValues()
            .filter(Boolean)
            .map((row) => row.slice(1).map((cell) => cell?.text ?? cell?.result ?? cell ?? ''));
    }

    if (extension === 'csv') {
        return parseCsv(await file.text());
    }

    if (extension === 'pdf') {
        const [pdfjs, worker] = await Promise.all([
            import('pdfjs-dist'),
            import('pdfjs-dist/build/pdf.worker.min.mjs?url'),
        ]);
        pdfjs.GlobalWorkerOptions.workerSrc = worker.default;
        const document = await pdfjs.getDocument({ data: await file.arrayBuffer() }).promise;
        const matrix = [
            ['student_id', 'student_name', ...getAssessmentColumns('all', isLab).map(({ key }) => key)],
        ];
        const studentIdPattern = new RegExp(
            `(^|[^\\w])(${roster.map(({ id }) => escapeRegex(id)).sort((a, b) => b.length - a.length).join('|')})(?![\\w])`,
            'i',
        );
        const numberPattern = /(?:^|\s)(\d+(?:\.\d+)?)(?=\s|$)/g;

        for (let pageNumber = 1; pageNumber <= document.numPages; pageNumber += 1) {
            const page = await document.getPage(pageNumber);
            const content = await page.getTextContent();
            const lines = new Map();

            content.items.forEach((item) => {
                if (!item.str?.trim()) return;
                const y = Math.round(item.transform[5] / 3) * 3;
                lines.set(y, [...(lines.get(y) ?? []), item.str.trim()]);
            });

            lines.forEach((items) => {
                const line = items.join(' ').replace(/\s+/g, ' ').trim();
                const idMatch = line.match(studentIdPattern);
                if (!idMatch) return;
                const student = roster.find(({ id }) => id.toLowerCase() === idMatch[2].toLowerCase());
                if (!student) return;

                const idIndex = line.toLowerCase().indexOf(idMatch[2].toLowerCase());
                const afterId = line.slice(idIndex + idMatch[2].length).trim();
                const firstScore = afterId.search(/\d+(?:\.\d+)?/);
                if (firstScore < 0) return;
                const name = afterId.slice(0, firstScore).trim().replace(/[|,;]+$/, '');
                const scores = [...afterId.slice(firstScore).matchAll(numberPattern)].map((match) => match[1]);
                matrix.push([student.id, name, ...scores]);
            });
        }

        if (matrix.length === 1) {
            throw new Error('No selectable-text student rows were found. Scanned PDFs need OCR and are not supported in this prototype.');
        }

        return matrix;
    }

    throw new Error('Choose an .xlsx, .csv or text-based .pdf file.');
}

function gradeFor(earned, possible) {
    if (!possible) return '—';
    const percentage = (earned / possible) * 100;
    if (percentage >= 80) return 'A+';
    if (percentage >= 75) return 'A';
    if (percentage >= 70) return 'A−';
    if (percentage >= 65) return 'B+';
    if (percentage >= 60) return 'B';
    if (percentage >= 50) return 'C';
    if (percentage >= 40) return 'D';
    return 'F';
}

function calculateTotal(values, assessments) {
    return assessments.reduce((sum, assessment) => (
        assessment.includedInTotal === false
            ? sum
            : sum + (Number(values?.[assessment.key]) || 0)
    ), 0);
}

function downloadBlob(blob, filename) {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    URL.revokeObjectURL(url);
}

function buildTemplateRows(scope, isLab, roster) {
    const columns = getAssessmentColumns(scope, isLab);
    const allColumns = getAssessmentColumns('all', isLab);
    const seedMarks = createInitialMarks(roster, allColumns);
    const headers = ['student_id', 'student_name', ...columns.map(({ key, headerLabel }) => headerLabel ?? key)];
    const rows = roster.map((student) => {
        const values = seedMarks[student.id];
        return [student.id, student.name, ...columns.map(({ key }) => values[key] ?? '')];
    });

    return { headers, rows, columns };
}

function makeFileName(isLab, extension) {
    return `acadex_${isLab ? 'lab' : 'theory'}_marks.${extension}`;
}

async function downloadWorkbook(isLab, roster) {
    const { default: ExcelJS } = await import('exceljs');
    const { headers, rows, columns } = buildTemplateRows('all', isLab, roster);
    const workbook = new ExcelJS.Workbook();
    workbook.creator = 'Acadex';
    const sheet = workbook.addWorksheet('Marks');
    sheet.columns = [
        { header: headers[0], key: headers[0], width: 18 },
        { header: headers[1], key: headers[1], width: 24 },
        ...columns.map((assessment, index) => ({
            header: headers[index + 2],
            key: assessment.key,
            width: 18,
        })),
    ];
    sheet.addRows(rows);
    sheet.getRow(1).font = { bold: true, color: { argb: 'FFFFFFFF' } };
    sheet.getRow(1).fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: 'FF1D3156' } };
    columns.forEach(({ key, label, max }, index) => {
        sheet.getCell(1, index + 3).note = `${label} · maximum ${max} marks`;
    });
    columns.forEach((assessment, index) => {
        if (!assessment.derived) return;
        const startColumn = columns.findIndex(({ key }) => key === assessment.sourceKeys[0]) + 3;
        const endColumn = columns.findIndex(({ key }) => key === assessment.sourceKeys.at(-1)) + 3;
        const columnName = (columnNumber) => {
            let number = columnNumber;
            let name = '';
            while (number > 0) {
                const remainder = (number - 1) % 26;
                name = String.fromCharCode(65 + remainder) + name;
                number = Math.floor((number - 1) / 26);
            }
            return name;
        };
        const start = columnName(startColumn);
        const end = columnName(endColumn);
        for (let rowNumber = 2; rowNumber <= rows.length + 1; rowNumber += 1) {
            sheet.getCell(rowNumber, index + 3).value = {
                formula: `IF(COUNT(${start}${rowNumber}:${end}${rowNumber})=0,"",AVERAGE(${start}${rowNumber}:${end}${rowNumber}))`,
                result: rows[rowNumber - 2][index],
            };
        }
    });
    sheet.views = [{ state: 'frozen', ySplit: 1 }];
    sheet.autoFilter = { from: 'A1', to: `${String.fromCharCode(64 + headers.length)}1` };

    const buffer = await workbook.xlsx.writeBuffer();
    downloadBlob(
        new Blob([buffer], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }),
        makeFileName(isLab, 'xlsx'),
    );
}

function downloadCsv(isLab, roster) {
    const { headers, rows } = buildTemplateRows('all', isLab, roster);
    const content = [headers, ...rows]
        .map((row) => row.map((cell) => {
            const value = String(cell ?? '');
            return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
        }).join(','))
        .join('\r\n');
    downloadBlob(new Blob([content], { type: 'text/csv;charset=utf-8' }), makeFileName(isLab, 'csv'));
}

async function downloadPdf(isLab, roster) {
    const { jsPDF } = await import('jspdf');
    const { headers, rows } = buildTemplateRows('all', isLab, roster);
    const pdf = new jsPDF({ orientation: 'landscape', format: 'a3' });
    const width = pdf.internal.pageSize.getWidth();
    pdf.setFont('helvetica', 'bold');
    pdf.setFontSize(18);
    pdf.text(`Acadex · ${isLab ? 'Lab' : 'Theory'} marks template`, 14, 17);
    pdf.setFont('helvetica', 'normal');
    pdf.setFontSize(9);
    pdf.text('Use one student per line. Keep the Student ID and assessment columns in the same order.', 14, 24);
    pdf.text('Seeded demo marks · one row per enrolled student · assessment marks are out of the stated maximum', 14, 30);

    const colWidth = (width - 28) / headers.length;
    let x = 14;
    pdf.setFillColor(29, 49, 86);
    pdf.rect(14, 37, width - 28, 10, 'F');
    pdf.setTextColor(255, 255, 255);
    pdf.setFont('helvetica', 'bold');
    pdf.setFontSize(6);
    headers.forEach((header, index) => {
        pdf.text(header.replace(/_/g, ' '), x + 1, 43.5, { maxWidth: colWidth - 2 });
        x += colWidth;
    });

    pdf.setTextColor(30, 43, 64);
    pdf.setFont('helvetica', 'normal');
    pdf.setFontSize(6);
    rows.forEach((row, rowIndex) => {
        const y = 50 + rowIndex * 4.5;
        if (rowIndex % 2 === 0) {
            pdf.setFillColor(245, 247, 251);
            pdf.rect(14, y - 3.2, width - 28, 4.5, 'F');
        }
        let cellX = 14;
        row.forEach((value) => {
            if (value !== '') pdf.text(String(value), cellX + 1, y, { maxWidth: colWidth - 2 });
            cellX += colWidth;
        });
    });
    pdf.setFontSize(6);
    pdf.setTextColor(107, 120, 139);
    pdf.text('PDF uploads need selectable text. Scanned or handwritten sheets require OCR.', 14, 288);
    pdf.save(makeFileName(isLab, 'pdf'));
}

function Stat({ icon: Icon, label, value, tone = 'blue' }) {
    return (
        <div className={`aum-stat aum-stat-${tone}`}>
            <span className="aum-stat-icon"><Icon size={16} /></span>
            <span className="aum-stat-copy"><small>{label}</small><strong>{value}</strong></span>
        </div>
    );
}

function MarkTable({ marks, scope, isLab, roster, limit }) {
    const columns = getAssessmentColumns(scope, isLab);
    const allAssessments = getAssessmentColumns('all', isLab);
    const rows = roster.slice(0, limit);

    return (
        <div className="aum-table-scroll">
            <table className="aum-table">
                <thead>
                    <tr>
                        <th>Student</th>
                        {columns.map(({ key, shortLabel, max }) => (
                            <th key={key} title={`Maximum ${max} marks`}>{shortLabel}<small>/{max}</small></th>
                        ))}
                        <th>Total</th>
                        <th>Grade</th>
                        <th>Sync</th>
                    </tr>
                </thead>
                <tbody>
                    {rows.map((student) => {
                        const values = marks[student.id] ?? {};
                        const total = calculateTotal(values, allAssessments);
                        const possible = allAssessments.reduce((sum, assessment) => (
                            assessment.includedInTotal === false || values[assessment.key] === ''
                                ? sum
                                : sum + assessment.max
                        ), 0);

                        return (
                            <tr key={student.id}>
                                <td><strong>{student.name}</strong><small>{student.id}</small></td>
                                {columns.map(({ key }) => (
                                    <td className="aum-score" key={key}>
                                        {values[key] === '' ? <span className="aum-empty-score">—</span> : values[key]}
                                    </td>
                                ))}
                                <td className="aum-total">{possible ? `${total} / ${possible}` : '—'}</td>
                                <td><span className="aum-grade">{gradeFor(total, possible)}</span></td>
                                <td><span className="aum-sync-pill"><Check size={12} /> Synced</span></td>
                            </tr>
                        );
                    })}
                </tbody>
            </table>
            <div className="aum-table-footer">
                <span>Showing {rows.length} of {roster.length} enrolled students</span>
                <span><ShieldCheck size={13} /> Student IDs matched to this section</span>
            </div>
        </div>
    );
}

export default function AutoUploadMarksPage() {
    const [scope, setScope] = useState('all');
    const [departmentKey, setDepartmentKey] = useState('');
    const [batch, setBatch] = useState('');
    const [section, setSection] = useState('');
    const [courseCode, setCourseCode] = useState('');
    const [semester, setSemester] = useState('Fall 2026');
    const [assignments, setAssignments] = useState(null);
    const [assignmentsError, setAssignmentsError] = useState('');
    const [isLoadingAssignments, setIsLoadingAssignments] = useState(false);
    const [sectionDetail, setSectionDetail] = useState(null);
    const [rosterError, setRosterError] = useState('');
    const [isLoadingRoster, setIsLoadingRoster] = useState(false);
    const [activeTab, setActiveTab] = useState('upload');
    const [file, setFile] = useState(null);
    const [parsed, setParsed] = useState(null);
    const [fileError, setFileError] = useState('');
    const [isParsing, setIsParsing] = useState(false);
    const [isDragging, setIsDragging] = useState(false);
    const roster = useMemo(
        () => (sectionDetail?.students ?? []).map(({ studentId, name }) => ({ id: studentId, name })),
        [sectionDetail],
    );
    const [marks, setMarks] = useState({});
    const [syncResult, setSyncResult] = useState(null);
    const inputRef = useRef(null);

    const selectedDepartment = DEPARTMENTS.find(({ value }) => value === departmentKey);
    const departmentAssignments = useMemo(
        () => (assignments ?? []).filter((assignment) => selectedDepartment && matchesDepartment(assignment, selectedDepartment)),
        [assignments, selectedDepartment],
    );
    const fixedBatchRange = useMemo(() => (
        departmentKey === 'swe'
            ? Array.from({ length: 10 }, (_, index) => String(40 + index))
            : departmentKey === 'cse'
                ? Array.from({ length: 8 }, (_, index) => String(65 + index))
                : null
    ), [departmentKey]);
    const batchOptions = useMemo(() => {
        const values = fixedBatchRange ?? [...new Set(departmentAssignments.map(({ batch: value }) => batchNumber(value)))];
        return [...values].sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));
    }, [departmentAssignments, fixedBatchRange]);
    const sectionAssignments = useMemo(
        () => departmentAssignments.filter((assignment) => batchNumber(assignment.batch) === batch),
        [departmentAssignments, batch],
    );
    const sectionOptions = useMemo(
        () => [...new Set(sectionAssignments.map(({ section: value }) => value))].sort(),
        [sectionAssignments],
    );
    const courseOptions = useMemo(() => {
        const courses = new Map();
        sectionAssignments
            .filter((assignment) => assignment.section === section)
            .forEach((assignment) => courses.set(assignment.courseCode, assignment));
        return [...courses.values()].sort((a, b) => a.courseCode.localeCompare(b.courseCode));
    }, [sectionAssignments, section]);
    const selectedAssignment = courseOptions.find(({ courseCode: code }) => code === courseCode);
    const courseIsLab = Boolean(selectedAssignment?.lab);
    const allAssessments = useMemo(() => getAssessmentColumns('all', courseIsLab), [courseIsLab]);
    const assessments = useMemo(
        () => getAssessmentColumns(scope, courseIsLab),
        [scope, courseIsLab],
    );
    const records = parsed?.records ?? [];
    const issues = parsed?.issues ?? [];
    const fileLabel = file?.name ?? '';

    useEffect(() => {
        const parts = termParts(semester);
        if (!parts) {
            setAssignments([]);
            setAssignmentsError('Choose a supported semester.');
            return undefined;
        }

        let alive = true;
        setAssignments(null);
        setAssignmentsError('');
        setIsLoadingAssignments(true);
        apiRequest(`/faculty/performance/sections?academicYear=${parts.year}&semester=${parts.semester}`)
            .then((result) => alive && setAssignments(result))
            .catch((error) => alive && setAssignmentsError(error.message))
            .finally(() => alive && setIsLoadingAssignments(false));
        return () => { alive = false; };
    }, [semester]);

    useEffect(() => {
        setDepartmentKey('');
        setBatch('');
        setSection('');
        setCourseCode('');
        setSectionDetail(null);
        setRosterError('');
        setFile(null);
        setParsed(null);
        setFileError('');
        setSyncResult(null);
    }, [semester]);

    useEffect(() => {
        if (!selectedAssignment) {
            setSectionDetail(null);
            setRosterError('');
            setIsLoadingRoster(false);
            return undefined;
        }

        const parts = termParts(semester);
        if (!parts) return undefined;
        let alive = true;
        setSectionDetail(null);
        setRosterError('');
        setIsLoadingRoster(true);
        apiRequest(`/faculty/performance/sections/detail?batch=${encodeURIComponent(selectedAssignment.batch)}`
            + `&courseCode=${encodeURIComponent(selectedAssignment.courseCode)}`
            + `&section=${encodeURIComponent(selectedAssignment.section)}`
            + `&academicYear=${parts.year}&semester=${parts.semester}`)
            .then((detail) => alive && setSectionDetail(detail))
            .catch((error) => alive && setRosterError(error.message))
            .finally(() => alive && setIsLoadingRoster(false));
        return () => { alive = false; };
    }, [selectedAssignment, semester]);

    useEffect(() => {
        setMarks(createInitialMarks(roster, allAssessments));
        setScope('all');
        setFile(null);
        setParsed(null);
        setFileError('');
        setSyncResult(null);
    }, [allAssessments, roster, selectedAssignment, semester]);

    async function handleFile(nextFile) {
        if (!nextFile) return;
        if (!selectedAssignment || roster.length === 0) {
            setFileError('Choose an assigned course and section with enrolled students before uploading.');
            return;
        }
        if (nextFile.size > 10 * 1024 * 1024) {
            setFile(null);
            setParsed(null);
            setFileError('This file is larger than 10 MB. Choose a smaller file and try again.');
            return;
        }
        setFile(nextFile);
        setParsed(null);
        setSyncResult(null);
        setFileError('');
        setIsParsing(true);

        try {
            const matrix = await matrixFromFile(nextFile, scope, roster, courseIsLab);
            const result = parseMatrix(matrix, scope, roster, courseIsLab);
            if (result.records.length === 0) {
                throw new Error(result.issues[0] ?? 'No valid student marks were found in this file.');
            }
            setParsed(result);
        } catch (error) {
            setFileError(error instanceof Error ? error.message : 'This file could not be read.');
        } finally {
            setIsParsing(false);
        }
    }

    async function downloadSafely(download) {
        setFileError('');
        try {
            await download();
        } catch (error) {
            setFileError(error instanceof Error ? error.message : 'The requested file could not be created.');
        }
    }

    function handleScopeChange(nextScope) {
        setScope(nextScope);
        setFile(null);
        setParsed(null);
        setFileError('');
        setSyncResult(null);
    }

    function applyMarks() {
        setMarks((current) => {
            const next = { ...current };
            records.forEach((record) => {
                const updates = Object.fromEntries(
                    Object.entries(record.values).filter(([, value]) => value !== ''),
                );
                const values = { ...next[record.id], ...updates };
                const average = allAssessments.find(({ derived }) => derived);
                if (average) {
                    values[average.key] = averageAssessmentValues(values, average);
                }
                next[record.id] = values;
            });
            return next;
        });
        setSyncResult({ count: records.length, filename: fileLabel, time: new Date() });
        setActiveTab('marks');
    }

    const scopeLabel = scope === 'all'
        ? 'All assessments'
        : allAssessments.find(({ key }) => key === scope)?.label;
    const templateRoster = roster.slice(0, 50);
    const maxTotal = allAssessments.reduce((sum, assessment) => (
        assessment.includedInTotal === false ? sum : sum + assessment.max
    ), 0);
    const syncCount = syncResult?.count ?? 0;

    return (
        <section className="aum-page">
            <div className="aum-heading-row">
                <div>
                    <div className="aum-eyebrow"><span /> FACULTY WORKSPACE <span className="aum-eyebrow-divider">/</span> MARKS</div>
                    <h2>One upload. Every mark in sync.</h2>
                    <p>Upload a single mark sheet and see how Acadex updates each academic record.</p>
                </div>
                <span className="aum-prototype-badge"><Sparkles size={14} /> Interactive prototype</span>
            </div>

            <div className="aum-context-card">
                <div className="aum-context-heading">
                    <span className="aum-context-icon"><BookOpen size={16} /></span>
                    <div>
                        <strong>Select Department, Batch, Section, Course &amp; Semester</strong>
                        <small>Only your assigned courses, sections, and enrolled students are available</small>
                    </div>
                    <span className="aum-enrolled-count">
                        <Users size={14} /> {isLoadingRoster ? 'Loading roster' : `${roster.length} enrolled`}
                    </span>
                </div>
                <div className="aum-context-fields">
                    <label className="aum-select-field aum-department-field">
                        <span>DEPARTMENT</span>
                        <span className="aum-select-wrap">
                            <select
                                value={departmentKey}
                                onChange={(event) => {
                                    setDepartmentKey(event.target.value);
                                    setBatch('');
                                    setSection('');
                                    setCourseCode('');
                                    setSectionDetail(null);
                                }}
                                disabled={isParsing}
                            >
                                <option value="">Select department</option>
                                {DEPARTMENT_GROUPS.map(({ label, departments }) => (
                                    <optgroup label={label} key={label}>
                                        {departments.map(({ value, label: departmentLabel }) => (
                                            <option value={value} key={value}>{departmentLabel}</option>
                                        ))}
                                    </optgroup>
                                ))}
                            </select><ChevronDown size={15} />
                        </span>
                    </label>
                    <label className="aum-select-field">
                        <span>BATCH</span>
                        <span className="aum-select-wrap">
                            <select
                                value={batch}
                                onChange={(event) => {
                                    setBatch(event.target.value);
                                    setSection('');
                                    setCourseCode('');
                                    setSectionDetail(null);
                                }}
                                disabled={!departmentKey || isLoadingAssignments || isParsing}
                            >
                                <option value="">Select batch</option>
                                {batchOptions.map((value) => <option value={value} key={value}>Batch {value}</option>)}
                            </select><ChevronDown size={15} />
                        </span>
                    </label>
                    <label className="aum-select-field">
                        <span>SECTION</span>
                        <span className="aum-select-wrap">
                            <select
                                value={section}
                                onChange={(event) => {
                                    setSection(event.target.value);
                                    setCourseCode('');
                                    setSectionDetail(null);
                                }}
                                disabled={!batch || sectionOptions.length === 0 || isParsing}
                            >
                                <option value="">Select section</option>
                                {sectionOptions.map((value) => <option value={value} key={value}>{value}</option>)}
                            </select><ChevronDown size={15} />
                        </span>
                    </label>
                    <label className="aum-select-field aum-course-field">
                        <span>COURSE</span>
                        <span className="aum-select-wrap">
                            <select
                                value={courseCode}
                                onChange={(event) => {
                                    setCourseCode(event.target.value);
                                    setSectionDetail(null);
                                }}
                                disabled={!section || courseOptions.length === 0 || isParsing}
                            >
                                <option value="">Select course</option>
                                {courseOptions.map((assignment) => (
                                    <option value={assignment.courseCode} key={assignment.courseCode}>
                                        {assignment.courseCode} · {assignment.courseName}{assignment.lab ? ' (Lab)' : ' (Theory)'}
                                    </option>
                                ))}
                            </select><ChevronDown size={15} />
                        </span>
                    </label>
                    <label className="aum-select-field">
                        <span>SEMESTER</span>
                        <span className="aum-select-wrap">
                            <select value={semester} onChange={(event) => setSemester(event.target.value)} disabled={isParsing}>
                                {TERMS.map((term) => <option key={term}>{term}</option>)}
                            </select><ChevronDown size={15} />
                        </span>
                    </label>
                </div>
                {assignmentsError && <p className="aum-context-error" role="alert">{assignmentsError}</p>}
                {!assignmentsError && !isLoadingAssignments && assignments && departmentKey && departmentAssignments.length === 0 && (
                    <p className="aum-context-error">No courses for this department are assigned to you for {semester}.</p>
                )}
                {rosterError && <p className="aum-context-error" role="alert">{rosterError}</p>}
                {selectedDepartment && batch && !sectionOptions.length && !isLoadingAssignments && (
                    <p className="aum-context-error">No assigned sections for Batch {batch} in {selectedDepartment.label} for {semester}.</p>
                )}
            </div>

            <div className="aum-workspace">
                <div className="aum-tabs" role="tablist" aria-label="Mark upload workspace">
                    <button
                        type="button"
                        role="tab"
                        aria-selected={activeTab === 'upload'}
                        className={activeTab === 'upload' ? 'is-active' : ''}
                        onClick={() => setActiveTab('upload')}
                    >
                        <CloudUpload size={16} /> Upload marks
                    </button>
                    <button
                        type="button"
                        role="tab"
                        aria-selected={activeTab === 'marks'}
                        className={activeTab === 'marks' ? 'is-active' : ''}
                        onClick={() => setActiveTab('marks')}
                    >
                        <Layers3 size={16} /> Mark entry
                        <span className="aum-tab-count">{syncResult ? syncCount : roster.length}</span>
                    </button>
                    <span className="aum-session-tag">{semester} <span>·</span> {section || 'No section selected'}</span>
                </div>

                {activeTab === 'upload' ? (
                    <div className="aum-upload-layout">
                        <div className="aum-upload-main">
                            <div className="aum-panel aum-upload-panel">
                                <div className="aum-panel-title-row">
                                    <div className="aum-panel-icon"><CloudUpload size={17} /></div>
                                    <div><h3>Upload assessment marks</h3><p>Choose the assessments included in your file, then review before applying.</p></div>
                                    <span className="aum-step-number">01 <span>/ 02</span></span>
                                </div>

                                <label className="aum-scope-label" htmlFor="aum-assessment-scope">ASSESSMENT SCOPE</label>
                                <div className="aum-scope-select">
                                    <select id="aum-assessment-scope" value={scope} onChange={(event) => handleScopeChange(event.target.value)} disabled={isParsing}>
                                        <option value="all">All assessments · consolidated sheet</option>
                                        {allAssessments.filter(({ derived }) => !derived).map(({ key, label }) => (
                                            <option value={key} key={key}>{label} only</option>
                                        ))}
                                    </select><ChevronDown size={16} />
                                </div>
                                <p className="aum-scope-hint">
                                    {scope === 'all'
                                        ? courseIsLab
                                            ? 'Lab assessments are averaged into 15 marks; performance, attendance, report and final complete the 100-mark rubric.'
                                            : 'Theory total /100: Quiz Average /15, assignment /5, presentation /8, attendance /7, midterm /25 and final /40.'
                                        : `This sheet will contain the ${scopeLabel} mark column. Other existing assessment marks are left unchanged.`}
                                </p>

                                {!selectedAssignment && (
                                    <div className="aum-alert aum-alert-info" role="status">
                                        <Info size={16} /><span>Select an assigned department, batch, section and course to upload marks.</span>
                                    </div>
                                )}

                                <div
                                    className={`aum-dropzone ${isDragging ? 'is-dragging' : ''} ${file ? 'has-file' : ''} ${!selectedAssignment || isLoadingRoster ? 'is-disabled' : ''}`}
                                    onDragOver={(event) => { event.preventDefault(); setIsDragging(true); }}
                                    onDragLeave={() => setIsDragging(false)}
                                    onDrop={(event) => {
                                        event.preventDefault();
                                        setIsDragging(false);
                                        handleFile(event.dataTransfer.files[0]);
                                    }}
                                >
                                    <input
                                        ref={inputRef}
                                        type="file"
                                        accept=".xlsx,.csv,.pdf"
                                        aria-label="Choose assessment marks file"
                                        disabled={!selectedAssignment || isLoadingRoster || roster.length === 0}
                                        onChange={(event) => {
                                            handleFile(event.target.files[0]);
                                            event.target.value = '';
                                        }}
                                    />
                                    <div className="aum-upload-symbol">
                                        {file ? <FileCheck2 size={23} /> : <CloudUpload size={24} />}
                                    </div>
                                    {file ? (
                                        <>
                                            <strong>{file.name}</strong>
                                            <span>{isParsing ? 'Reading and checking your file…' : `${(file.size / 1024).toFixed(1)} KB · Click to choose another file`}</span>
                                        </>
                                    ) : (
                                        <>
                                            <strong>Drop your mark sheet here</strong>
                                            <span>or <button type="button" disabled={!selectedAssignment || isLoadingRoster || roster.length === 0} onClick={() => inputRef.current?.click()}>browse files</button> from your computer</span>
                                        </>
                                    )}
                                    <div className="aum-file-types">
                                        <span><FileSpreadsheet size={13} /> XLSX</span>
                                        <span><FileText size={13} /> CSV</span>
                                        <span><FileText size={13} /> PDF</span>
                                        <span className="aum-file-size">Max 10 MB</span>
                                    </div>
                                </div>

                                {fileError && (
                                    <div className="aum-alert aum-alert-error" role="alert">
                                        <CircleAlert size={16} /><span>{fileError}</span>
                                        <button type="button" aria-label="Dismiss error" onClick={() => setFileError('')}><X size={15} /></button>
                                    </div>
                                )}

                                {parsed && !isParsing && (
                                    <div className="aum-validation">
                                        <div className="aum-validation-heading">
                                            <span className="aum-validation-icon"><CheckCircle2 size={17} /></span>
                                            <div><strong>File checked</strong><small>{records.length} student{records.length === 1 ? '' : 's'} ready to update</small></div>
                                            <span className="aum-valid-tag">READY TO APPLY</span>
                                        </div>
                                        {issues.length > 0 && (
                                            <div className="aum-issues">
                                                <CircleAlert size={14} />
                                                <span>{issues.length} row{issues.length === 1 ? '' : 's'} skipped: {issues.slice(0, 2).join(' ')}{issues.length > 2 ? ` + ${issues.length - 2} more.` : ''}</span>
                                            </div>
                                        )}
                                        <div className="aum-preview-table">
                                            <table>
                                                <thead><tr><th>STUDENT ID</th><th>STUDENT</th>{assessments.slice(0, 3).map(({ key, shortLabel }) => <th key={key}>{shortLabel.toUpperCase()}</th>)}{assessments.length > 3 && <th>+{assessments.length - 3} MORE</th>}</tr></thead>
                                                <tbody>
                                                    {records.slice(0, 4).map((record) => (
                                                        <tr key={record.id}>
                                                            <td>{record.id}</td><td>{record.name}</td>
                                                            {assessments.slice(0, 3).map(({ key }) => <td key={key}>{record.values[key] === '' ? '—' : record.values[key]}</td>)}
                                                            {assessments.length > 3 && <td className="aum-more-cell">{Object.values(record.values).filter((value) => value !== '').length} marks</td>}
                                                        </tr>
                                                    ))}
                                                </tbody>
                                            </table>
                                            {records.length > 4 && <span className="aum-preview-more">and {records.length - 4} more students</span>}
                                        </div>
                                        <button type="button" className="aum-apply-button" onClick={applyMarks} disabled={records.length === 0}>
                                            <CheckCircle2 size={16} /> Apply marks to {records.length} student{records.length === 1 ? '' : 's'} <ArrowRight size={15} />
                                        </button>
                                        <p className="aum-review-note"><ShieldCheck size={13} /> You can review these marks in Mark entry before anything is finalized.</p>
                                    </div>
                                )}

                                {!parsed && !fileError && selectedAssignment && roster.length > 0 && (
                                    <div className="aum-upload-footnote"><ShieldCheck size={14} /> Only marks for enrolled student IDs are accepted. Blank cells never overwrite existing marks.</div>
                                )}
                            </div>
                            <div className="aum-prototype-notice"><Info size={15} /><span><strong>Prototype mode</strong> · Applying marks updates this preview only. No student or teacher portal is connected yet.</span></div>
                        </div>

                        <aside className="aum-upload-aside">
                            <div className="aum-panel aum-template-panel">
                                <div className="aum-aside-heading">
                                    <span className="aum-template-icon"><ArrowDownToLine size={17} /></span>
                                    <div>
                                        <h3>{courseIsLab ? 'Lab marks template' : 'Theory marks template'}</h3>
                                        <p>{courseIsLab
                                            ? 'Seeded 100-mark rubric; the average of three assessments (15 marks) is counted.'
                                            : 'Seeded 100-mark rubric; three quizzes /15 each are averaged into Quiz Average /15.'}</p>
                                    </div>
                                </div>
                                <div className="aum-format-row">
                                    <span className="aum-format-file"><span className="aum-format-icon aum-xlsx"><FileSpreadsheet size={16} /></span><span><strong>Seeded Excel template</strong><small>50 students · editable · .xlsx</small></span></span>
                                    <button type="button" aria-label="Download Excel template" disabled={!selectedAssignment || isLoadingRoster || roster.length < 50} onClick={() => downloadSafely(() => downloadWorkbook(courseIsLab, templateRoster))}><Download size={15} /></button>
                                </div>
                                <div className="aum-format-row">
                                    <span className="aum-format-file"><span className="aum-format-icon aum-csv"><FileText size={16} /></span><span><strong>Seeded CSV template</strong><small>50 students · plain text · .csv</small></span></span>
                                    <button type="button" aria-label="Download CSV template" disabled={!selectedAssignment || isLoadingRoster || roster.length < 50} onClick={() => downloadSafely(() => downloadCsv(courseIsLab, templateRoster))}><Download size={15} /></button>
                                </div>
                                <div className="aum-format-row">
                                    <span className="aum-format-file"><span className="aum-format-icon aum-pdf"><FileText size={16} /></span><span><strong>Seeded PDF template</strong><small>50 students · reference sheet · .pdf</small></span></span>
                                    <button type="button" aria-label="Download PDF template" disabled={!selectedAssignment || isLoadingRoster || roster.length < 50} onClick={() => downloadSafely(() => downloadPdf(courseIsLab, templateRoster))}><Download size={15} /></button>
                                </div>
                                <div className="aum-template-rule"><Info size={14} /><span>The template is the seeded demo file. Keep student IDs unchanged; edit the marks before uploading.</span></div>
                                {selectedAssignment && !isLoadingRoster && roster.length < 50 && (
                                    <span className="aum-sample-caption">50 enrolled students are required for the seeded demo template; this section has {roster.length}.</span>
                                )}
                                {roster.length >= 50 && (
                                    <span className="aum-sample-caption">50 demo students · ready to upload · all {courseIsLab ? 'lab' : 'theory'} assessments</span>
                                )}
                            </div>

                            <div className="aum-panel aum-sync-panel">
                                <div className="aum-sync-title"><span><RefreshCw size={15} /></span><div><h3>One upload, connected records</h3><p>What this prototype simulates</p></div></div>
                                <div className="aum-sync-item"><span><Check size={13} /></span><div><strong>Teacher gradebook</strong><small>Assessment columns + class totals</small></div></div>
                                <div className="aum-sync-item"><span><Check size={13} /></span><div><strong>Student portal</strong><small>Individual marks + grade summary</small></div></div>
                                <div className="aum-sync-item"><span><Check size={13} /></span><div><strong>Performance analysis</strong><small>Updated course progress</small></div></div>
                                <div className="aum-sync-item"><span><Check size={13} /></span><div><strong>Academic records</strong><small>Section and semester results</small></div></div>
                                <div className="aum-demo-label"><Sparkles size={12} /> DEMONSTRATION ONLY · NO PORTALS CONNECTED</div>
                            </div>
                        </aside>
                    </div>
                ) : (
                    <div className="aum-mark-entry">
                        {syncResult && (
                            <div className="aum-success-banner" role="status">
                                <span className="aum-success-icon"><BadgeCheck size={20} /></span>
                                <div><strong>Marks applied across the Acadex demo</strong><small>{syncCount} students updated from {syncResult.filename} · {syncResult.time.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })}</small></div>
                                <span className="aum-demo-stamp"><Sparkles size={13} /> SIMULATED SYNC</span>
                            </div>
                        )}
                        <div className="aum-marks-toolbar">
                            <div><span className="aum-eyebrow">MARK ENTRY</span><h3>{selectedAssignment ? `${selectedAssignment.courseCode} · ${selectedAssignment.courseName}` : 'Select an assigned class'}</h3><p>{semester} <span>·</span> Batch {batch || '—'} <span>·</span> {section || '—'} · {roster.length} enrolled students</p></div>
                            <div className="aum-mark-toolbar-actions">
                                <label className="aum-table-scope">
                                    <span>SHOW</span>
                                    <select value={scope} onChange={(event) => handleScopeChange(event.target.value)} disabled={isParsing}>
                                        <option value="all">All assessments</option>
                                        {allAssessments.filter(({ derived }) => !derived).map(({ key, label }) => <option value={key} key={key}>{label}</option>)}
                                    </select><ChevronDown size={14} />
                                </label>
                                <button type="button" className="aum-secondary-button" onClick={() => setActiveTab('upload')} disabled={!selectedAssignment}><CloudUpload size={15} /> Upload marks</button>
                            </div>
                        </div>
                        <div className="aum-mark-summary">
                            <Stat icon={Users} label="ENROLLED" value={roster.length} />
                            <Stat icon={FileCheck2} label="MARKS ON FILE" value={`${roster.length} / ${roster.length}`} tone="green" />
                            <Stat icon={GraduationCap} label="AVERAGE TOTAL" value={`${roster.length ? Math.round(roster.reduce((sum, student) => sum + calculateTotal(marks[student.id], allAssessments), 0) / roster.length) : 0} / ${maxTotal}`} tone="violet" />
                            <Stat icon={ShieldCheck} label="RECORD STATUS" value={syncResult ? 'Just updated' : 'Demo data'} tone="amber" />
                        </div>
                        <div className="aum-panel aum-gradebook-panel">
                            <div className="aum-gradebook-header">
                                <div><h3>Assessment gradebook</h3><p>{syncResult ? `Showing the latest upload · ${syncResult.filename}` : 'A preview of how student marks appear after upload'}</p></div>
                                <span className="aum-live-badge"><span /> LIVE PREVIEW</span>
                            </div>
                            <MarkTable marks={marks} scope={scope} isLab={courseIsLab} roster={roster} limit={roster.length} />
                            <div className="aum-gradebook-note"><Info size={14} /><span>
                                {courseIsLab
                                    ? 'Lab total: assessment average /15 + performance /25 + attendance /10 + report /10 + final /40. Blank marks are not counted as zero.'
                                    : 'Theory total /100: Quiz Average /15 + assignment /5 + presentation /8 + attendance /7 + midterm /25 + final /40. Individual quizzes are inputs only and are not added separately.'}
                            </span></div>
                        </div>
                    </div>
                )}
            </div>

            <div className="aum-bottom-caption"><ShieldCheck size={13} /> Acadex faculty tools <span>·</span> Your academic data stays within the selected course and section</div>
        </section>
    );
}
