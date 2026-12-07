from dataclasses import dataclass
from datetime import date


@dataclass(frozen=True)
class StationLocation:
    station_id: str
    latitude: float | None
    longitude: float | None

    @property
    def has_coordinates(self) -> bool:
        return self.latitude is not None and self.longitude is not None


@dataclass(frozen=True)
class DailyValue:
    date: date
    value: float | None


@dataclass(frozen=True)
class StationFeed:
    station_id: str
    rainfall_reanalysis: tuple[DailyValue, ...]
    simulated_discharge: DailyValue
    rainfall_forecast: tuple[DailyValue, ...]
