export default function FacultyToolPage({ title, description }) {
    return (
        <section className="panel">
            <small className="kicker">FACULTY TOOL</small>
            <h2 className="tool-title">{title}</h2>
            <p className="tool-description">{description}</p>
            <p className="empty">
                This tool is not connected yet. No files or academic records have been changed.
            </p>
        </section>
    );
}
