#import <Foundation/Foundation.h>
NS_ASSUME_NONNULL_BEGIN
// Serial diagnostic owner. Only verified local model directories are accepted.
@interface MossIOSBridge : NSObject
@property(nonatomic, readonly) NSInteger sampleRate;
- (nullable instancetype)initWithRoot:(NSURL *)root error:(NSError **)error NS_SWIFT_NAME(init(root:));
// Separate roots allow the serialized installer to supply its two verified package directories.
- (nullable instancetype)initWithTTSRoot:(NSURL *)ttsRoot codecRoot:(NSURL *)codecRoot error:(NSError **)error NS_SWIFT_NAME(init(ttsRoot:codecRoot:));
- (nullable NSData *)renderText:(NSString *)text cancelled:(BOOL (^)(void))cancelled
                          error:(NSError **)error NS_SWIFT_NAME(render(text:cancelled:));
@end
NS_ASSUME_NONNULL_END
