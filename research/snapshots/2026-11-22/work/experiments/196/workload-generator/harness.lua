-- Explicit test doubles, not wrk or a running DeathStarBench service.
package.preload['socket'] = function() return {gettime=function() return 12345.678 end} end
wrk={format=function(method,path,headers,body)
 io.write(method,'\t',path,'\t',headers['Content-Type'],'\t',body,'\n')
 return body
end}
dofile('compose-post.lua')
for i=1,20 do request() end
