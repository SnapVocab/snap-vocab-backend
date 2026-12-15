package vn.ptit.snapvocab.dictionary.domain.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MeaningDTO {
    /** ID liên kết nghĩa trong word_definitions để form gửi lại nghĩa cần giữ hoặc sửa. */
    private Long id;

    private String definition;

    private String definitionLang;

    private String example;

    private String pos;

    private String subPos;

    private List<String> links;
}

