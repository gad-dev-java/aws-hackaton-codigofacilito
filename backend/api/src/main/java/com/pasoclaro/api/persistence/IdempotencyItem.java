package com.pasoclaro.api.persistence;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey;

@Getter @Setter @NoArgsConstructor @DynamoDbBean
public class IdempotencyItem {
    private String pk;
    private String sk;
    private String idempotencyKey;
    private String requestHash;
    private String status;
    private String leaseOwner;
    private Long leaseUntil;
    private Integer responseStatus;
    private String body;
    private Boolean generationReserved;
    private Long expiresAt;

    @DynamoDbPartitionKey @DynamoDbAttribute("PK") public String getPk() { return pk; }
    @DynamoDbSortKey @DynamoDbAttribute("SK") public String getSk() { return sk; }
}
