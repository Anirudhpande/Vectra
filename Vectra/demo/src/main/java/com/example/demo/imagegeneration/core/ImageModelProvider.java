
package com.example.demo.imagegeneration.core;

import com.example.demo.credentials.model.API;

import java.util.List;

public interface ImageModelProvider {

    List<ImageModel> getAvailableModels(API api) throws Exception;
}
