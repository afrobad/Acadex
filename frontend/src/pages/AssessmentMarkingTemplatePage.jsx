import { useEffect, useMemo, useState } from 'react';
import { FileSpreadsheet, FileText, RefreshCw } from 'lucide-react';

import { apiRequest } from '../services/api';
import '../styles/facultyTools.css';

const TERMS = ['Fall 2026', 'Spring 2027', 'Summer 2027', 'Fall 2027'];
const ASSESSMENTS = [
    'Presentation',
    'Project Presentation',
    'Project Demonstration',
    'Lab Performance/Evaluation Viva',
    'Lab Final Viva'
];

function termParts(term) {
    const match = /^(Fall|Spring|Summer) (\d{4})$/.exec(term);
    return match ? { semester: match[1], year: match[2] } : null;
}

function cellValue(row, key) {
    return row[key] ?? '';
}

function downloadBlob(blob, filename) {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    URL.revokeObjectURL(url);
}

export default function AssessmentMarkingTemplatePage() {
    const [term, setTerm] = useState(TERMS[0]);
    const [assignments, setAssignments] = useState([]);
    const [selectedSectionKey, setSelectedSectionKey] = useState('');
    const [selectedCourseKey, setSelectedCourseKey] = useState('');
    const [students, setStudents] = useState([]);
    const [assignmentError, setAssignmentError] = useState('');
    const [studentError, setStudentError] = useState('');
    const [loadingAssignments, setLoadingAssignments] = useState(false);
    const [loadingStudents, setLoadingStudents] = useState(false);
    const [assessmentType, setAssessmentType] = useState(ASSESSMENTS[0]);
    const [participation, setParticipation] = useState('Individual');
    const [membersPerGroup, setMembersPerGroup] = useState(3);
    const [membersPerGroupInput, setMembersPerGroupInput] = useState('3');
    const [columnCountInput, setColumnCountInput] = useState('2');
    const [columnNames, setColumnNames] = useState(['Column 1', 'Column 2']);
    const [rows, setRows] = useState([]);
    const [spreadsheetUrl, setSpreadsheetUrl] = useState('');
    const [exportError, setExportError] = useState('');

    const sectionOptions = useMemo(() => {
        const unique = new Map();
        assignments.forEach((assignment) => {
            const key = `${assignment.department || ''}|${assignment.batch}|${assignment.section}`;
            unique.set(key, { ...assignment, sectionKey: key });
        });
        return [...unique.values()].sort((a, b) => (
            `${a.batch}|${a.section}`.localeCompare(`${b.batch}|${b.section}`, undefined, { numeric: true })
        ));
    }, [assignments]);

    const selectedSection = useMemo(
        () => sectionOptions.find((item) => item.sectionKey === selectedSectionKey),
        [sectionOptions, selectedSectionKey]
    );

    const sectionCourses = useMemo(() => {
        if (!selectedSection) return [];
        return assignments.filter((assignment) => (
            assignment.batch === selectedSection.batch
            && assignment.section === selectedSection.section
            && assignment.department === selectedSection.department
        ));
    }, [assignments, selectedSection]);

    const selectedAssignment = sectionCourses.find((item) => item.key === selectedCourseKey);

    useEffect(() => {
        const parts = termParts(term);
        let active = true;
        setAssignments([]);
        setSelectedSectionKey('');
        setSelectedCourseKey('');
        setStudents([]);
        setRows([]);
        setAssignmentError('');
        setLoadingAssignments(true);

        apiRequest(`/faculty/performance/sections?academicYear=${parts.year}&semester=${parts.semester}`)
            .then((result) => {
                if (!active) return;
                const uniqueAssignments = result.map((assignment) => ({
                    ...assignment,
                    key: `${assignment.department || ''}|${assignment.batch}|${assignment.courseCode}|${assignment.section}`
                }));
                setAssignments(uniqueAssignments);
            })
            .catch((error) => {
                if (active) setAssignmentError(error.message);
            })
            .finally(() => {
                if (active) setLoadingAssignments(false);
            });

        return () => { active = false; };
    }, [term]);

    useEffect(() => {
        if (!selectedAssignment) {
            setStudents([]);
            setRows([]);
            setStudentError('');
            return undefined;
        }

        const parts = termParts(term);
        let active = true;
        setStudents([]);
        setRows([]);
        setStudentError('');
        setLoadingStudents(true);

        apiRequest(`/faculty/performance/sections/detail?batch=${encodeURIComponent(selectedAssignment.batch)}`
            + `&courseCode=${encodeURIComponent(selectedAssignment.courseCode)}`
            + `&section=${encodeURIComponent(selectedAssignment.section)}`
            + `&academicYear=${parts.year}&semester=${parts.semester}`)
            .then((detail) => {
                if (active) setStudents(detail.students || []);
            })
            .catch((error) => {
                if (active) setStudentError(error.message);
            })
            .finally(() => {
                if (active) setLoadingStudents(false);
            });

        return () => { active = false; };
    }, [selectedAssignment, term]);

    function resizeColumns(nextCount) {
        const numericCount = Number(nextCount);
        const count = Math.max(0, Math.min(12, Number.isFinite(numericCount) ? numericCount : 0));
        setColumnCountInput(String(count));
        setColumnNames((current) => Array.from(
            { length: count },
            (_, index) => current[index] || `Column ${index + 1}`
        ));
        setRows([]);
    }

    function handleColumnCountChange(value) {
        setColumnCountInput(value);
        if (!/^\d+$/.test(value)) return;
        const count = Number(value);
        if (count < 0 || count > 12) return;
        setColumnNames((current) => Array.from(
            { length: count },
            (_, index) => current[index] || `Column ${index + 1}`
        ));
        setRows([]);
    }

    function resizeMembers(nextCount) {
        const count = Math.max(2, Math.min(10, Number(nextCount) || 2));
        setMembersPerGroup(count);
        setMembersPerGroupInput(String(count));
        setRows([]);
    }

    function handleMembersCountChange(value) {
        setMembersPerGroupInput(value);
        if (!/^\d+$/.test(value)) return;
        const count = Number(value);
        if (count < 2 || count > 10) return;
        setMembersPerGroup(count);
        setRows([]);
    }

    function generateTemplate() {
        if (!selectedAssignment || students.length === 0) {
            setStudentError('Choose an assigned course and section with enrolled students first.');
            return;
        }
        const count = students.length;
        const generatedRows = Array.from({ length: count }, (_, index) => {
            const row = { id: `${Date.now()}-${index}` };
            if (participation === 'Individual') {
                row.studentName = students[index].name || '';
                row.studentId = students[index].studentId || '';
            } else {
                row.groupNo = Math.floor(index / membersPerGroup) + 1;
                row.groupName = '';
                row.memberName = students[index].name || '';
                row.memberId = students[index].studentId || '';
                row.projectLink = '';
            }
            if (participation === 'Individual') row.projectLink = '';
            columnNames.forEach((_, columnIndex) => {
                row[`custom${columnIndex}`] = '';
            });
            row.mark = '';
            row.feedback = '';
            return row;
        });
        setRows(generatedRows);
        setStudentError('');
        setExportError('');
    }

    const columns = useMemo(() => {
        const identityColumns = participation === 'Individual'
            ? [
                { key: 'studentName', label: 'Student name' },
                { key: 'studentId', label: 'Student ID' },
                { key: 'projectLink', label: 'Project / presentation link' }
            ]
            : [
                { key: 'groupNo', label: 'Group No' },
                { key: 'groupName', label: 'Group name' },
                { key: 'projectLink', label: 'Presentation link' },
                { key: 'memberName', label: 'Member name' },
                { key: 'memberId', label: 'Member ID' }
            ];
        return [
            ...identityColumns,
            ...columnNames.map((label, index) => ({ key: `custom${index}`, label: label || `Column ${index + 1}` })),
            { key: 'mark', label: participation === 'Group' ? 'Individual mark' : 'Mark' },
            { key: 'feedback', label: participation === 'Group' ? 'Individual feedback' : 'Faculty feedback' }
        ];
    }, [columnNames, membersPerGroup, participation]);

    function updateCell(rowId, key, value) {
        setRows((current) => {
            const target = current.find((row) => row.id === rowId);
            if (!target) return current;
            const groupLevelField = participation === 'Group'
                && ['groupName', 'projectLink'].includes(key);
            return current.map((row) => {
                if (groupLevelField && row.groupNo === target.groupNo) {
                    return { ...row, [key]: value };
                }
                return row.id === rowId ? { ...row, [key]: value } : row;
            });
        });
    }

    async function exportExcel() {
        if (rows.length === 0) return;
        try {
            setExportError('');
            const { default: ExcelJS } = await import('exceljs');
            const workbook = new ExcelJS.Workbook();
            const sheet = workbook.addWorksheet('Assessment Marks');
            sheet.addRow(['Assessment', assessmentType]);
            sheet.addRow(['Course', `${selectedAssignment.courseCode} - ${selectedAssignment.courseName}`]);
            sheet.addRow(['Batch / Section / Term', `${selectedAssignment.batch} / ${selectedAssignment.section} / ${term}`]);
            sheet.addRow([]);
            sheet.addRow(columns.map((column) => column.label));
            rows.forEach((row) => sheet.addRow(columns.map((column) => cellValue(row, column.key))));
            if (participation === 'Group') {
                const groupColumnIndexes = ['groupNo', 'groupName', 'projectLink']
                    .map((key) => columns.findIndex((column) => column.key === key) + 1);
                let first = 0;
                while (first < rows.length) {
                    let last = first;
                    while (last + 1 < rows.length && rows[last + 1].groupNo === rows[first].groupNo) {
                        last += 1;
                    }
                    if (last > first) {
                        const firstSheetRow = first + 6;
                        const lastSheetRow = last + 6;
                        groupColumnIndexes.forEach((columnIndex) => {
                            sheet.mergeCells(firstSheetRow, columnIndex, lastSheetRow, columnIndex);
                            sheet.getCell(firstSheetRow, columnIndex).alignment = {
                                vertical: 'middle',
                                horizontal: 'center',
                                wrapText: true
                            };
                        });
                    }
                    first = last + 1;
                }
            }
            sheet.views = [{ state: 'frozen', ySplit: 5 }];
            sheet.getRow(5).font = { bold: true, color: { argb: 'FFFFFFFF' } };
            sheet.getRow(5).fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: 'FF243E78' } };
            sheet.columns.forEach((column) => { column.width = 22; });
            const buffer = await workbook.xlsx.writeBuffer();
            const blob = new Blob([buffer], {
                type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
            });
            downloadBlob(blob, `assessment-${selectedAssignment.courseCode}-${selectedAssignment.section}.xlsx`);
        } catch (error) {
            setExportError(`Excel export failed: ${error.message}`);
        }
    }

    async function exportPdf() {
        if (rows.length === 0) return;
        try {
            setExportError('');
            const { jsPDF } = await import('jspdf');
            const pdf = new jsPDF({ orientation: 'landscape', format: 'a3' });
            pdf.setFontSize(15);
            pdf.text(`${assessmentType} - ${selectedAssignment.courseCode}`, 12, 14);
            pdf.setFontSize(9);
            pdf.text(`${selectedAssignment.batch} / Section ${selectedAssignment.section} / ${term}`, 12, 21);
            const pageWidth = pdf.internal.pageSize.getWidth();
            const margin = 12;
            const rowHeight = 8;
            const columnWidth = (pageWidth - margin * 2) / columns.length;
            let y = 31;
            function drawCell(value, columnIndex, top, height, header = false) {
                const left = margin + columnIndex * columnWidth;
                pdf.setFillColor(
                    header ? 36 : 255,
                    header ? 62 : 255,
                    header ? 120 : 255
                );
                pdf.setDrawColor(220, 225, 235);
                pdf.rect(left, top, columnWidth, height, 'FD');
                pdf.setTextColor(header ? 255 : 45, header ? 255 : 55, header ? 255 : 75);
                pdf.setFontSize(7);
                const text = pdf.splitTextToSize(String(value ?? ''), columnWidth - 4)[0] || '';
                if (text) {
                    pdf.text(text, left + 2, top + Math.min(height - 1, Math.max(4, height / 2 + 2)));
                }
            }
            function drawHeader() {
                columns.forEach((column, index) => {
                    drawCell(column.label, index, y - 5, rowHeight, true);
                });
                y += rowHeight;
            }
            function newPage() {
                pdf.addPage();
                y = 14;
                drawHeader();
            }
            function ensureSpace(height) {
                if (y + height > pdf.internal.pageSize.getHeight() - 12) {
                    newPage();
                }
            }
            drawHeader();
            if (participation === 'Group') {
                const mergedKeys = ['groupNo', 'groupName', 'projectLink'];
                const mergedColumnIndexes = mergedKeys.map(
                    (key) => columns.findIndex((column) => column.key === key)
                );
                let first = 0;
                while (first < rows.length) {
                    let last = first;
                    while (last + 1 < rows.length && rows[last + 1].groupNo === rows[first].groupNo) {
                        last += 1;
                    }
                    const span = last - first + 1;
                    ensureSpace(span * rowHeight);
                    mergedColumnIndexes.forEach((columnIndex, index) => {
                        drawCell(
                            cellValue(rows[first], mergedKeys[index]),
                            columnIndex,
                            y - 5,
                            span * rowHeight
                        );
                    });
                    for (let rowIndex = first; rowIndex <= last; rowIndex += 1) {
                        columns.forEach((column, columnIndex) => {
                            if (!mergedColumnIndexes.includes(columnIndex)) {
                                drawCell(cellValue(rows[rowIndex], column.key), columnIndex, y - 5, rowHeight);
                            }
                        });
                        y += rowHeight;
                    }
                    first = last + 1;
                }
            } else {
                rows.forEach((row) => {
                    ensureSpace(rowHeight);
                    columns.forEach((column, columnIndex) => {
                        drawCell(cellValue(row, column.key), columnIndex, y - 5, rowHeight);
                    });
                    y += rowHeight;
                });
            }
            pdf.save(`assessment-${selectedAssignment.courseCode}-${selectedAssignment.section}.pdf`);
        } catch (error) {
            setExportError(`PDF export failed: ${error.message}`);
        }
    }

    return (
        <section className="faculty-tool-page">
            <header className="faculty-tool-header">
                <div>
                    <small className="kicker">FACULTY TOOL</small>
                    <h2 className="tool-title">Assessment Marking Template Generator</h2>
                    <p className="tool-description">Create a roster-based rubric for an assigned course and export it for marking.</p>
                </div>
            </header>

            <div className="panel">
                <h3>Template setup</h3>
                <p className="muted">Only courses and sections assigned to your signed-in faculty account are available.</p>
                <div className="faculty-tool-grid">
                    <label className="faculty-field">
                        Semester
                        <select value={term} onChange={(event) => setTerm(event.target.value)}>
                            {TERMS.map((value) => <option key={value}>{value}</option>)}
                        </select>
                    </label>
                    <label className="faculty-field">
                        Assigned section
                        <select value={selectedSectionKey} onChange={(event) => {
                            setSelectedSectionKey(event.target.value);
                            setSelectedCourseKey('');
                        }} disabled={loadingAssignments || sectionOptions.length === 0}>
                            <option value="">
                                {loadingAssignments
                                    ? 'Loading assigned sections...'
                                    : sectionOptions.length === 0
                                        ? 'No assigned sections for this term'
                                        : 'Select batch / section'}
                            </option>
                            {sectionOptions.map((item) => (
                                <option key={item.sectionKey} value={item.sectionKey}>
                                    {item.department ? `${item.department} · ` : ''}Batch {item.batch} · Section {item.section}
                                </option>
                            ))}
                        </select>
                    </label>
                    <label className="faculty-field">
                        Assigned course
                        <select value={selectedCourseKey} onChange={(event) => setSelectedCourseKey(event.target.value)}
                            disabled={!selectedSection || loadingAssignments || sectionCourses.length === 0}>
                            <option value="">
                                {!selectedSection
                                    ? 'Select a section first'
                                    : sectionCourses.length === 0
                                        ? 'No assigned courses in this section'
                                        : 'Select assigned course'}
                            </option>
                            {sectionCourses.map((item) => (
                                <option key={item.key} value={item.key}>
                                    {item.courseCode} · {item.courseName}
                                </option>
                            ))}
                        </select>
                    </label>
                    <label className="faculty-field">
                        Assessment type
                        <select value={assessmentType} onChange={(event) => setAssessmentType(event.target.value)}>
                            {ASSESSMENTS.map((value) => <option key={value}>{value}</option>)}
                        </select>
                    </label>
                    <label className="faculty-field">
                        Participation
                        <select value={participation} onChange={(event) => {
                            setParticipation(event.target.value);
                            setRows([]);
                        }}>
                            <option>Individual</option>
                            <option>Group</option>
                        </select>
                    </label>
                    {participation === 'Group' && (
                        <label className="faculty-field">
                            Members per group (2–10)
                            <div className="faculty-number-stepper">
                                <button type="button" aria-label="Decrease members per group"
                                    disabled={membersPerGroup <= 2}
                                    onClick={() => resizeMembers(membersPerGroup - 1)}>−</button>
                                <input type="number" min="2" max="10" step="1" inputMode="numeric"
                                    value={membersPerGroupInput}
                                    onChange={(event) => handleMembersCountChange(event.target.value)}
                                    onBlur={() => resizeMembers(membersPerGroupInput)} />
                                <button type="button" aria-label="Increase members per group"
                                    disabled={membersPerGroup >= 10}
                                    onClick={() => resizeMembers(membersPerGroup + 1)}>+</button>
                            </div>
                        </label>
                    )}
                    <label className="faculty-field">
                        Custom rubric columns (0–12)
                        <div className="faculty-number-stepper">
                            <button type="button" aria-label="Decrease rubric columns"
                                disabled={columnNames.length <= 0}
                                onClick={() => resizeColumns(columnNames.length - 1)}>−</button>
                            <input type="number" min="0" max="12" step="1" inputMode="numeric"
                                value={columnCountInput}
                                onChange={(event) => handleColumnCountChange(event.target.value)}
                                onBlur={() => resizeColumns(columnCountInput)} />
                            <button type="button" aria-label="Increase rubric columns"
                                disabled={columnNames.length >= 12}
                                onClick={() => resizeColumns(columnNames.length + 1)}>+</button>
                        </div>
                    </label>
                </div>

                <div className="faculty-column-names">
                    {columnNames.map((value, index) => (
                        <label className="faculty-field" key={index}>
                            Column {index + 1} name
                            <input value={value} onChange={(event) => {
                                const next = [...columnNames];
                                next[index] = event.target.value;
                                setColumnNames(next);
                                setRows([]);
                            }} />
                        </label>
                    ))}
                </div>

                {assignmentError && <p className="error">{assignmentError}</p>}
                {studentError && <p className="error">{studentError}</p>}
                {selectedAssignment && (
                    <p className="muted">
                        {loadingStudents ? 'Loading roster...' : `${students.length} enrolled students`}
                    </p>
                )}
                {participation === 'Group' && (
                    <p className="faculty-demo-note">
                        Group mode creates one row and a separate mark for each enrolled member. Group numbers follow roster order; group names and presentation links are shared across each group.
                    </p>
                )}
                <button className="primary" type="button" onClick={generateTemplate} disabled={loadingStudents || !selectedAssignment}>
                    <RefreshCw size={16} /> Generate template
                </button>
            </div>

            <div className="panel">
                <div className="faculty-tool-header">
                    <div>
                        <h3>Generated rubric</h3>
                        <p className="muted">{rows.length ? `${rows.length} marking rows` : 'Generate a template to edit marks and feedback.'}</p>
                    </div>
                    <div className="faculty-tool-actions">
                        <button className="secondary-button" type="button" onClick={exportExcel} disabled={!rows.length}>
                            <FileSpreadsheet size={16} /> Export Excel
                        </button>
                        <button className="secondary-button" type="button" onClick={exportPdf} disabled={!rows.length}>
                            <FileText size={16} /> Export PDF
                        </button>
                    </div>
                </div>
                {rows.length > 0 && (
                    <>
                        <div className="faculty-tool-table-wrap">
                            <table className="faculty-tool-table">
                                <thead>
                                    <tr>{columns.map((column) => <th key={column.key}>{column.label}</th>)}</tr>
                                </thead>
                                <tbody>
                                    {rows.map((row, rowIndex) => {
                                        const isGroupStart = rowIndex === 0
                                            || rows[rowIndex - 1].groupNo !== row.groupNo;
                                        let groupRowSpan = 1;
                                        if (participation === 'Group' && isGroupStart) {
                                            while (
                                                rowIndex + groupRowSpan < rows.length
                                                && rows[rowIndex + groupRowSpan].groupNo === row.groupNo
                                            ) {
                                                groupRowSpan += 1;
                                            }
                                        }
                                        return (
                                            <tr key={row.id}>
                                                {columns.map((column) => {
                                                    const groupLevelField = participation === 'Group'
                                                        && ['groupNo', 'groupName', 'projectLink'].includes(column.key);
                                                    if (groupLevelField && !isGroupStart) return null;

                                                    const fixed = participation === 'Group'
                                                        ? ['groupNo', 'memberName', 'memberId'].includes(column.key)
                                                        : ['studentName', 'studentId'].includes(column.key);
                                                    const placeholder = column.key === 'groupName'
                                                        ? 'Enter group name'
                                                        : column.key === 'projectLink' && participation === 'Group'
                                                            ? 'Enter presentation link'
                                                            : undefined;
                                                    return (
                                                        <td key={column.key} rowSpan={groupLevelField ? groupRowSpan : undefined}>
                                                            {fixed
                                                                ? cellValue(row, column.key)
                                                                : <input aria-label={column.label}
                                                                    placeholder={placeholder}
                                                                    value={cellValue(row, column.key)}
                                                                    onChange={(event) => updateCell(row.id, column.key, event.target.value)} />}
                                                        </td>
                                                    );
                                                })}
                                            </tr>
                                        );
                                    })}
                                </tbody>
                            </table>
                        </div>
                        <label className="faculty-field faculty-sheet-link">
                            Google Sheet link (optional)
                            <input type="url" placeholder="Paste a Google Sheets URL for reference"
                                value={spreadsheetUrl} onChange={(event) => setSpreadsheetUrl(event.target.value)} />
                        </label>
                        {spreadsheetUrl.startsWith('https://docs.google.com/spreadsheets/') && (
                            <a className="faculty-sheet-open" href={spreadsheetUrl} target="_blank" rel="noreferrer">
                                Open linked sheet
                            </a>
                        )}
                        <p className="faculty-demo-note">
                            Google Sheets live editing and synchronization require a configured Google service account; this page currently exports Excel/PDF and does not sync external sheet edits.
                        </p>
                    </>
                )}
                {exportError && <p className="error">{exportError}</p>}
            </div>
        </section>
    );
}
