"""Create PathSense backend tables and default hazard categories."""

from alembic import op
from sqlalchemy import table, column, Integer, String

from app.database.base import Base
from app import models  # noqa: F401 - register ORM tables on Base.metadata

revision = "0001_initial_backend"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    bind = op.get_bind()
    Base.metadata.create_all(bind=bind, checkfirst=True)
    categories = table(
        "hazard_categories",
        column("slug", String),
        column("name", String),
    )
    op.bulk_insert(
        categories,
        [
            {"slug": "pothole", "name": "Pothole"},
            {"slug": "obstacle", "name": "Obstacle"},
            {"slug": "construction", "name": "Construction"},
            {"slug": "stairs", "name": "Stairs"},
            {"slug": "blocked_path", "name": "Blocked path"},
            {"slug": "uneven_surface", "name": "Uneven surface"},
            {"slug": "traffic", "name": "Traffic"},
            {"slug": "other", "name": "Other"},
        ],
    )


def downgrade() -> None:
    bind = op.get_bind()
    Base.metadata.drop_all(bind=bind, checkfirst=True)
