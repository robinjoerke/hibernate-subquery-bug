# Hibernate 7.1 Criteria API Bug Demonstration

This project demonstrates a bug in Hibernate's Criteria API where entity-to-entity comparison in an `IN` predicate incorrectly uses the foreign key column instead of the primary key.

## Project Structure

```
hibernate-bug-demo/
├── pom.xml
├── src/main/java/com/example/
│   ├── BugDemo.java              # Detailed demonstration
│   ├── model/
│   │   ├── BaseModel.java        # Abstract base with ID
│   │   ├── Audit.java            # Parent entity
│   │   └── Project.java          # Child entity with FK to Audit
│   └── util/
│       └── HibernateUtil.java    # EntityManager helper
└── src/main/resources/META-INF/
    └── persistence.xml            # JPA configuration
```

## The Bug

**Database Schema:**
- `audits` table: `id`, `name`
- `projects` table: `id`, `name`, `audit_id` (FK to audits)

**Buggy Criteria Query:**
```java
CriteriaBuilder cb = em.getCriteriaBuilder();
CriteriaQuery<Long> criteriaQuery = cb.createQuery(Long.class);
Root<Project> root = criteriaQuery.from(Project.class);

Subquery<Project> subquery = criteriaQuery.subquery(Project.class);
Root<Audit> subroot = subquery.from(Audit.class);
subquery.select(subroot.join(Audit_.project));  // Returns Project entities

criteriaQuery.select(root.get(BaseModel_.id))
             .where(root.in(subquery));  // BUG: Uses audit_id instead of id
```

**Generated SQL (WRONG):**
```sql
SELECT p1_0.id 
FROM projects p1_0 
WHERE p1_0.audit_id IN (
    SELECT p2_0.id 
    FROM audits a1_0 
    JOIN projects p2_0 ON a1_0.id = p2_0.audit_id
)
```

**Expected SQL (CORRECT):**
```sql
SELECT p1_0.id 
FROM projects p1_0 
WHERE p1_0.id IN (
    SELECT p2_0.id 
    FROM audits a1_0 
    JOIN projects p2_0 ON a1_0.id = p2_0.audit_id
)
```

## Why This is a Bug

1. **Semantic mismatch**: The subquery returns `Project` entities, and the main query compares `Project` root against those entities. Entity comparison should always use primary keys.

2. **Inconsistent behavior**: If you flip the relationship (FK on Audit instead of Project), the same code generates correct SQL. The FK direction shouldn't matter.

3. **Violates JPA semantics**: Two entities are equal if their primary keys are equal, regardless of FK relationships.

## Workaround

Explicitly compare IDs instead of entities:

```java
criteriaQuery.select(root.get(BaseModel_.id))
             .where(root.get(BaseModel_.id).in(subquery));  // ✅ Works correctly
```

## Building and Running

### Prerequisites
- Java 17+
- Maven 3.6+

### Build
```bash
cd hibernate-bug-demo
mvn clean compile
```

### Run the Demo

```bash
mvn exec:java -Dexec.mainClass="com.example.BugDemo"
```

## Expected Output

You should see SQL output showing:
```sql
WHERE p1_0.audit_id IN (SELECT p2_0.id ...)
```

This demonstrates the bug: `audit_id` (foreign key) is being compared to `p2_0.id` (primary key of projects), which is semantically incorrect.

## Affected Versions 
- Hibernate 7.1.16.Final
- Hibernate 7.2.4.Final
- Hibernate 6.6.42.Final
  - Use commented out `hibernate-jpamodelgen` dependency and remove `hibernate-processor` dependency to test with Hibernate 6.6

## Dependencies

- Hibernate ORM 7.1.16
- Jakarta Persistence API 3.2
- H2 Database 2.2.224 (in-memory)
- SLF4J 2.0.9

## License

This is a minimal bug demonstration project - use freely. Published under MIT License
