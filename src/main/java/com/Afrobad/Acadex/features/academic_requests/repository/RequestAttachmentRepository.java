package com.Afrobad.Acadex.features.academic_requests.repository;
import com.Afrobad.Acadex.features.academic_requests.entity.RequestAttachment; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface RequestAttachmentRepository extends JpaRepository<RequestAttachment,Long>{List<RequestAttachment> findByRequestId(Long requestId);}
