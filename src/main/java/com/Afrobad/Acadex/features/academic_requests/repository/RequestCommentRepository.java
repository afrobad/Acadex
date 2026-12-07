package com.Afrobad.Acadex.features.academic_requests.repository;
import com.Afrobad.Acadex.features.academic_requests.entity.RequestComment; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface RequestCommentRepository extends JpaRepository<RequestComment,Long>{List<RequestComment> findByRequestIdOrderByCreatedAtAsc(Long requestId);}
