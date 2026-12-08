import { LEVELS } from './perfCommon';

export default function LevelPill({ level, small }) {
    const l = LEVELS[level] || LEVELS.NO_DATA;
    return <span className={`pa-pill pa-${l.cls}${small ? ' pa-sm' : ''}`}>{l.label}</span>;
}
