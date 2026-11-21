import json
from typing import Optional, Union, Any
from sqlalchemy.orm import Session
from . import models as m

def log_audit(
    db: Session,
    action: str,
    entity_type: str,
    entity_id: Optional[Union[str, int]] = None,
    user_id: Optional[int] = None,
    details: Optional[Union[str, dict, list]] = None,
    commit: bool = True
) -> m.AuditLog:
    """
    Records an immutable audit log entry for security and governance tracking.
    """
    details_str: Optional[str] = None
    if details is not None:
        if isinstance(details, (dict, list)):
            try:
                details_str = json.dumps(details)
            except Exception:
                details_str = str(details)
        else:
            details_str = str(details)

    log_entry = m.AuditLog(
        user_id=user_id,
        action=str(action).strip().upper(),
        entity_type=str(entity_type).strip().lower(),
        entity_id=str(entity_id).strip() if entity_id is not None else None,
        details=details_str
    )
    db.add(log_entry)
    if commit:
        db.commit()
        db.refresh(log_entry)
    return log_entry
