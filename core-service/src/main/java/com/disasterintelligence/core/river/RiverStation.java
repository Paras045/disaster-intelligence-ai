package com.disasterintelligence.core.river;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import java.util.UUID;

@Entity
@Table(name = "river_stations")
public class RiverStation {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 200)
    private String name;

    @Column(name = "river_name", nullable = false, length = 200)
    private String riverName;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(Point, 4326)")
    private Point location;

    protected RiverStation() {
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getRiverName() {
        return riverName;
    }

    public Point getLocation() {
        return location;
    }
}
