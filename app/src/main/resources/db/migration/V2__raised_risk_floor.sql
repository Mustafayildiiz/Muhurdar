-- The level to which an approver has raised the risk of a record. Later revisions cannot go below
-- it, whatever system they are about (docs/02, "Risk"); risk_floor alone does not tell the two apart.
ALTER TABLE changes
    ADD COLUMN raised_risk_floor VARCHAR(16),
    ADD CONSTRAINT chk_changes_raised_risk_floor CHECK (raised_risk_floor IN ('LOW', 'MEDIUM', 'HIGH')),
    ADD CONSTRAINT chk_changes_floor_gte_raised CHECK (
        (CASE risk_floor WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2 WHEN 'HIGH' THEN 3 END)
        >=
        (CASE raised_risk_floor WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2 WHEN 'HIGH' THEN 3 END)
    );
