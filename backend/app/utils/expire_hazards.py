from app.database.connection import SessionLocal
from app.services.hazard_service import expire_stale_hazards


def main() -> None:
    with SessionLocal() as db:
        count = expire_stale_hazards(db)
        print(f"Expired {count} hazard report(s)")


if __name__ == "__main__":
    main()
