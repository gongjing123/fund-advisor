package com.fundadvisor.integration.llm;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.models.*;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionMessageParam;
import com.openai.models.chat.completions.ChatCompletionUserMessageParam;

public class Mytest {


    public static void main(String[] args) {
        OpenAIClient client = OpenAIOkHttpClient.builder()
//                .apiKey("sk-dCmf6LYAX7DxT3t_OkQS3PLuMyz_H0szFaJNCIeoyoeGBzYJhnCkx50VnbE")
//                .baseUrl("https://code.claudex.us.ci/v1")
                .apiKey("sk-pkPx0S4mH2ihuAKURNCobUHfl7BunrS3FuWbmug0jviqh9WB")
                .baseUrl("https://newapi.zhx47.top/v1")
                .build();

//        ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
//                .model("claude-3-5-sonnet-20241022")
//                .addMessage(ChatCompletionMessageParam.ofUser(
//                        ChatCompletionUserMessageParam.builder()
//                                .content("Hello!")
//                                .build()))
//                .build();


        ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                //.model("google/gemini-3-flash")
               .model("gpt-5.4")
                .addMessage(ChatCompletionMessageParam.ofUser(
                        ChatCompletionUserMessageParam.builder()
                                .content("你好!")
                                .build()))
                .build();

        ChatCompletion completion = client.chat().completions().create(params);
        System.out.println(completion.choices().get(0).message().content());
    }
}


