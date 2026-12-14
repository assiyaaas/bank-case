package com.example.bankcase.persistence;

import com.example.bankcase.domain.CaseNumber;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class CaseJpa {

    private final EntityManager em;

    public CaseJpa(EntityManager em) {
        this.em = em;
    }

    public void insert(CaseEntity row) {
        em.persist(row);
    }

    public Optional<CaseEntity> find(UUID id) {
        return Optional.ofNullable(em.find(CaseEntity.class, id));
    }

    public List<CaseEntity> all() {
        return em.createQuery("""
                        select c from CaseEntity c
                        order by c.createdAt desc, c.businessKey
                        """, CaseEntity.class)
                .getResultList();
    }

    public int count(CaseNumber number) {
        Long n = em.createQuery("""
                        select count(c) from CaseEntity c
                        where c.businessKey = :key
                        """, Long.class)
                .setParameter("key", number.value())
                .getSingleResult();
        return n.intValue();
    }

    public void flush() {
        em.flush();
    }
}
