// Only known messages from the editor and platform vault are translated.
// Never interpolate the key, the headers or provider diagnostics.
export function providerStatusText(value:string):ResourceStr{
  switch(value){
    case 'VERTEX_KEY_REQUIRED':return $r('app.string.repo_err_api_key_required');
    case 'VERTEX_MODEL_REQUIRED':return $r('app.string.repo_err_vertex_model_required');
    case 'VERTEX_COUNT_INVALID':return $r('app.string.repo_err_vertex_invalid_token_count');
    case 'VERTEX_CONFIG_INVALID':return $r('app.string.provider_i18n_vertex_config_invalid');
    case 'VERTEX_PROJECT_REQUIRED':return $r('app.string.provider_url_vertex_project_required');
    case 'VERTEX_THINKING_UNSUPPORTED':return $r('app.string.provider_err_vertex_thinking_unsupported');
    case 'VERTEX_MODEL_INVALID':return $r('app.string.provider_url_vertex_model_invalid');
    case '服务已保存':return $r('app.string.pang_profile_saved');
    case '安全存储的 API Key 不能超过 1024 字节，可关闭保存密钥':return $r('app.string.pang_profile_key_too_long');
    case '自定义请求头合计超过安全存储 1024 字节上限，请精简后保存':return $r('app.string.pang_profile_headers_too_long');
    case '系统安全存储写入失败，密钥未保存；可关闭保存密钥后重试':return $r('app.string.pang_profile_key_write_failed');
    case '无法读取已保存密钥，请重新填写；原配置尚未改动':return $r('app.string.pang_profile_key_read_failed');
    case '配置已更新，但旧密钥清理失败；卸载应用可清理其安全存储':return $r('app.string.pang_profile_key_cleanup_failed');
    default:return value;
  }
}
