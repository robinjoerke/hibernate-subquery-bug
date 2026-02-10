package com.example;

import com.example.model.Audit;
import com.example.model.Audit_;
import com.example.model.BaseModel_;
import com.example.model.Project;
import com.example.model.Project_;
import com.example.util.HibernateUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import java.util.List;

public class BugDemo {

    public static void main(String[] args) {
        EntityManager em = null;
        try {
            em = HibernateUtil.getEntityManager();
            
            // Setup test data
            setupTestData(em);
            
            System.out.println("\n========================================");
            System.out.println("DEMONSTRATING THE BUG");
            System.out.println("========================================\n");
            
            // Demonstrate the bug with entity-to-entity comparison
            System.out.println("--- Test 1: Using root.in(subquery) - BUGGY ---");
            demonstrateBuggyQuery(em);
            
            System.out.println("\n--- Test 2: Using root.get(ID).in(subquery) - CORRECT ---");
            demonstrateCorrectQuery(em);

            System.out.println("--- Test 3: Using root.in(subquery) - With Audit Subquery CORRECT ---");
            demonstrateCorrectInverseQuery(em);
        } finally {
            if (em != null) {
                em.close();
            }
            HibernateUtil.shutdown();
        }
    }

    private static void setupTestData(EntityManager em) {
        em.getTransaction().begin();

        // Create audits
        Audit audit1 = new Audit("Audit 1");
        Audit audit2 = new Audit("Audit 2");

        em.persist(audit1);
        em.persist(audit2);

        em.flush();
        
        // Create projects linked to audits. (projects are created in opposite order in hopes to get "flipped ID association"
        Project project2 = new Project("Project 2", audit2);
        em.persist(project2);
        Project project1 = new Project("Project 1", audit1);
        em.persist(project1);


        em.getTransaction().commit();
        
        System.out.println("Test data created:");
        System.out.println("  Audit 1 (ID=" + audit1.getId() + ") -> Project 1 (ID=" + project1.getId() + ")");
        System.out.println("  Audit 2 (ID=" + audit2.getId() + ") -> Project 2 (ID=" + project2.getId() + ")");
    }

    /**
     * BUGGY: Using root.in(subquery) where root is Project entity
     * This generates: WHERE p1_0.audit_id IN (SELECT p2_0.id FROM ...)
     * which compares audit_id (FK) against project IDs - WRONG!
     */
    private static void demonstrateBuggyQuery(EntityManager em) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Project> criteriaQuery = cb.createQuery(Project.class);
        Root<Project> root = criteriaQuery.from(Project.class);
        
        // Subquery selecting Projects via Audit join
        Subquery<Project> subquery = criteriaQuery.subquery(Project.class);
        Root<Audit> subroot = subquery.from(Audit.class);
        subquery.select(subroot.join(Audit_.project))
                .where(cb.equal(subroot.get(Audit_.name), "Audit 1"));  // Assumes Audit_ has project relationship
        
        // BUGGY: Comparing entity to entity - Hibernate uses FK incorrectly
        criteriaQuery.select(root)
                     .where(root.in(subquery));
        
        System.out.println("Expected: Should find all projects that have an  called 'Audit 1'");
        System.out.println("Actual SQL will show: WHERE p1_0.audit_id IN (subquery with project IDs)");
        System.out.println("This is WRONG - comparing audit_id against project IDs!\n");
        
        List<Project> projects = em.createQuery(criteriaQuery)
                                  .setMaxResults(10)
                                  .getResultList();
        
        System.out.println("Results: " + projects.size() + " projects found");
        System.out.println("Project Name: " + projects.stream().findFirst().map(p -> p.getName()).orElse("No projects found"));
        System.out.println("Expected Result: 'Project 1'");
    }

    /**
     * CORRECT: Using root.get(ID).in(subquery)
     * This generates: WHERE p1_0.id IN (SELECT p2_0.id FROM ...)
     * which correctly compares project IDs - CORRECT!
     */
    private static void demonstrateCorrectQuery(EntityManager em) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Project> criteriaQuery = cb.createQuery(Project.class);
        Root<Project> root = criteriaQuery.from(Project.class);
        
        // Subquery selecting Project IDs via Audit join
        Subquery<Long> subquery = criteriaQuery.subquery(Long.class);
        Root<Audit> subroot = subquery.from(Audit.class);
        
        // Note: This assumes a OneToMany relationship from Audit to Project
        // If you don't have this, use: subroot.get(Audit_.id) and join differently
        // For this demo, we'll select the project ID through the join
        subquery
                .select(subroot.join(Audit_.project).get(BaseModel_.id))
                .where(cb.equal(subroot.get(Audit_.name), "Audit 1"));
        
        // CORRECT: Explicitly comparing IDs
        criteriaQuery.select(root)
                     .where(root.get(BaseModel_.id).in(subquery));

        System.out.println("Expected: Should find all projects that have an  called 'Audit 1'");
        System.out.println("Actual SQL will show: WHERE p1_0.id IN (subquery with project IDs)");
        System.out.println("This is CORRECT - comparing project IDs!\n");

        List<Project> projects = em.createQuery(criteriaQuery)
                .setMaxResults(10)
                .getResultList();

        System.out.println("Results: " + projects.size() + " projects found");
        System.out.println("Project Name: " + projects.stream().findFirst().map(p -> p.getName()).orElse("No projects found"));
        System.out.println("Expected Result: 'Project 1'");

    }

    /**
     * CORRECT: Using root.in(subquery) where root is Audit entity
     * This generates: WHERE p1_0.audit_id IN (SELECT p2_0.id FROM ...)
     * which compares audit_id (FK) against project IDs - WRONG!
     */
    private static void demonstrateCorrectInverseQuery(EntityManager em) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Audit> criteriaQuery = cb.createQuery(Audit.class);
        Root<Audit> root = criteriaQuery.from(Audit.class);

        // Subquery selecting Audits via Project join
        Subquery<Audit> subquery = criteriaQuery.subquery(Audit.class);
        Root<Project> subroot = subquery.from(Project.class);
        subquery.select(subroot.join(Project_.audit))
                .where(cb.equal(subroot.get(Project_.name), "Project 1"));  // Assumes Project_ has audit relationship

        // BUGGY: Comparing entity to entity - Hibernate uses FK incorrectly
        criteriaQuery.select(root)
                .where(root.in(subquery));

        System.out.println("Expected: Should find all audits that have an  called 'Project 1'");
        System.out.println("Actual SQL will show: WHERE p1_0.project_id IN (subquery with audit IDs)");
        System.out.println("This is WRONG - comparing project_id against audit IDs!\n");

        List<Audit> audits = em.createQuery(criteriaQuery)
                .setMaxResults(10)
                .getResultList();

        System.out.println("Results: " + audits.size() + " audits found");
        System.out.println("Audit Name: " + audits.stream().findFirst().map(p -> p.getName()).orElse("No audits found"));
        System.out.println("Expected Result: 'Audit 1'");
    }
}
