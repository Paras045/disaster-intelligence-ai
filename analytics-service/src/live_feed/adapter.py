from datetime import date
from typing import Protocol, Sequence

from .models import StationFeed, StationLocation


class DataSourceAdapter(Protocol):
    source: str

    def fetch_batch(
        self,
        stations: Sequence[StationLocation],
        as_of: date,
    ) -> list[StationFeed]:
        """Fetch recent rainfall, forecast rainfall, and discharge for a batch."""
