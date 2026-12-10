package io.github.animusxov.dispatch.agency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A police agency: the tenant boundary. Every other row belongs to exactly one agency. */
@Entity
@Table(name = "agencies")
public class Agency {

    @Id
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    protected Agency() {
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
