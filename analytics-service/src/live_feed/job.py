import logging
import math
from datetime import date, datetime, timezone
from typing import Sequence

from .adapter import DataSourceAdapter
from .errors import DataSourceError
from .models import StationLocation
from .store import PostgresLiveStore

LOGGER = logging.getLogger(__name__)


class LiveFeedJob:
    def __init__(
        self,
        adapter: DataSourceAdapter,
        store: PostgresLiveStore,
        batch_size: int = 20,
    ):
        self.adapter = adapter
        self.store = store
        self.batch_size = max(1, batch_size)

    def refresh(
        self,
        stations: Sequence[StationLocation],
        fetched_at: datetime | None = None,
    ) -> None:
        if not stations:
            LOGGER.warning("Live feed refresh skipped: no stations were supplied")
            return
        fetched_at = fetched_at or datetime.now(timezone.utc)
        if fetched_at.tzinfo is None:
            fetched_at = fetched_at.replace(tzinfo=timezone.utc)
        as_of = fetched_at.date()

        self.store.ensure_schema()
        self.store.upsert_station_mappings(stations, self.adapter.source)

        valid_stations = []
        invalid_stations = []
        for station in stations:
            if self._has_valid_coordinates(station):
                valid_stations.append(station)
            else:
                invalid_stations.append(station)

        if invalid_stations:
            LOGGER.warning(
                "Live feed has no valid coordinates for %s station(s)",
                len(invalid_stations),
            )
            self.store.mark_batch_missing(
                invalid_stations,
                self.adapter.source,
                as_of,
                fetched_at,
            )

        for batch in self._batches(valid_stations):
            try:
                feeds = self.adapter.fetch_batch(batch, as_of)
            except DataSourceError:
                LOGGER.exception(
                    "Live provider request failed for a batch of %s stations",
                    len(batch),
                )
                self.store.mark_batch_missing(
                    batch,
                    self.adapter.source,
                    as_of,
                    fetched_at,
                )
                continue

            feeds_by_id = {feed.station_id: feed for feed in feeds}
            requested_ids = {station.station_id for station in batch}
            missing_ids = requested_ids - feeds_by_id.keys()
            unexpected_ids = feeds_by_id.keys() - requested_ids
            if unexpected_ids:
                LOGGER.warning(
                    "Ignoring provider data for %s unexpected station(s)",
                    len(unexpected_ids),
                )
            if missing_ids:
                missing_stations = [
                    station
                    for station in batch
                    if station.station_id in missing_ids
                ]
                LOGGER.warning(
                    "Provider response omitted %s station(s)",
                    len(missing_stations),
                )
                self.store.mark_batch_missing(
                    missing_stations,
                    self.adapter.source,
                    as_of,
                    fetched_at,
                )
            valid_feeds = [
                feeds_by_id[station.station_id]
                for station in batch
                if station.station_id in feeds_by_id
            ]
            self.store.save_feeds(
                valid_feeds,
                self.adapter.source,
                fetched_at,
            )

    def _batches(
        self,
        stations: Sequence[StationLocation],
    ):
        for index in range(0, len(stations), self.batch_size):
            yield stations[index:index + self.batch_size]

    @staticmethod
    def _has_valid_coordinates(station: StationLocation) -> bool:
        if not station.has_coordinates:
            return False
        latitude = station.latitude
        longitude = station.longitude
        return (
            latitude is not None
            and longitude is not None
            and math.isfinite(latitude)
            and math.isfinite(longitude)
            and -90 <= latitude <= 90
            and -180 <= longitude <= 180
        )
